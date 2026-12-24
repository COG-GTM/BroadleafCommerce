/*-
 * #%L
 * BroadleafCommerce Framework
 * %%
 * Copyright (C) 2009 - 2026 Broadleaf Commerce
 * %%
 * Licensed under the Broadleaf Fair Use License Agreement, Version 1.0
 * (the "Fair Use License" located  at http://license.broadleafcommerce.org/fair_use_license-1.0.txt)
 * unless the restrictions on use therein are violated and require payment to Broadleaf in which case
 * the Broadleaf End User License Agreement (EULA), Version 1.1
 * (the "Commercial License" located at http://license.broadleafcommerce.org/commercial_license-1.1.txt)
 * shall apply.
 * 
 * Alternatively, the Commercial License may be replaced with a mutually agreed upon license (the "Custom License")
 * between you and Broadleaf Commerce. You may not use this file except in compliance with the applicable license.
 * #L%
 */
package org.broadleafcommerce.core.util.queue;

import org.apache.solr.common.SolrInputDocument;
import org.apache.zookeeper.CreateMode;
import org.apache.zookeeper.ZooDefs;
import org.apache.zookeeper.ZooKeeper;
import org.apache.zookeeper.server.ServerCnxnFactory;
import org.apache.zookeeper.server.ZooKeeperServer;
import org.broadleafcommerce.core.search.service.solr.indexer.DefaultSolrIndexQueueProvider;
import org.broadleafcommerce.core.search.service.solr.indexer.FullReindexCommand;
import org.broadleafcommerce.core.search.service.solr.indexer.IncrementalUpdateCommand;
import org.broadleafcommerce.core.search.service.solr.indexer.SolrUpdateCommand;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class ZookeeperDistributedQueueDeserializationTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private ServerCnxnFactory factory;
    private ZooKeeper zk;

    @Before
    public void startZookeeper() throws Exception {
        ZooKeeperServer server = new ZooKeeperServer(tmp.newFolder("snap"), tmp.newFolder("log"), 2000);
        factory = ServerCnxnFactory.createFactory(new InetSocketAddress("127.0.0.1", 0), 10);
        factory.startup(server);
        CountDownLatch connected = new CountDownLatch(1);
        zk = new ZooKeeper("127.0.0.1:" + factory.getLocalPort(), 10000, event -> {
            if (event.getState() == org.apache.zookeeper.Watcher.Event.KeeperState.SyncConnected) {
                connected.countDown();
            }
        });
        Assert.assertTrue(connected.await(10, TimeUnit.SECONDS));
        GadgetMarker.triggered = false;
    }

    @After
    public void stopZookeeper() throws Exception {
        if (zk != null) {
            zk.close();
        }
        if (factory != null) {
            factory.shutdown();
        }
    }

    @Test
    public void solrCommandsRoundTripThroughTheQueue() throws Exception {
        ZookeeperDistributedQueue<Serializable> queue = solrQueue("roundtrip");

        SolrInputDocument doc = new SolrInputDocument();
        doc.addField("id", "product_1");
        doc.addField("price", 19.99d);
        doc.addField("activeDate", new Date());
        doc.addField("category", Arrays.asList("a", "b"));
        queue.put(new IncrementalUpdateCommand(Collections.singletonList(doc), Collections.singletonList("id:old")));
        queue.put(new FullReindexCommand());

        IncrementalUpdateCommand incremental = (IncrementalUpdateCommand) queue.poll(5, TimeUnit.SECONDS);
        Assert.assertNotNull(incremental);
        Assert.assertEquals("product_1", incremental.getSolrInputDocuments().get(0).getFieldValue("id"));
        Assert.assertEquals(Collections.singletonList("id:old"), incremental.getDeleteQueries());
        Assert.assertTrue(queue.poll(5, TimeUnit.SECONDS) instanceof FullReindexCommand);
    }

    @Test
    public void commandsBuiltWithArrayListAndImmutableListsRoundTrip() throws Exception {
        ZookeeperDistributedQueue<Serializable> queue = solrQueue("lists");

        SolrInputDocument doc = new SolrInputDocument();
        doc.addField("id", "product_2");
        doc.addField("tags", new ArrayList<>(List.of("x", "y")));
        queue.put(new IncrementalUpdateCommand(List.of(doc), new ArrayList<>(List.of("id:a", "id:b"))));

        IncrementalUpdateCommand command = (IncrementalUpdateCommand) queue.poll(5, TimeUnit.SECONDS);
        Assert.assertNotNull(command);
        Assert.assertEquals("product_2", command.getSolrInputDocuments().get(0).getFieldValue("id"));
        Assert.assertEquals(List.of("id:a", "id:b"), command.getDeleteQueries());
    }

    @Test
    public void commandsBuiltWithCollectionsNCopiesRoundTrip() throws Exception {
        ZookeeperDistributedQueue<Serializable> queue = solrQueue("ncopies");

        queue.put(new IncrementalUpdateCommand(Collections.emptyList(), Collections.nCopies(2, "id:a")));

        IncrementalUpdateCommand command = (IncrementalUpdateCommand) queue.poll(5, TimeUnit.SECONDS);
        Assert.assertNotNull(command);
        Assert.assertEquals(List.of("id:a", "id:a"), command.getDeleteQueries());
    }

    @Test
    public void disallowedClassIsRejectedWithoutRunningItsReadObject() throws Exception {
        ZookeeperDistributedQueue<Serializable> queue = solrQueue("malicious");
        String entryFolder = queue.getQueueEntryFolder();
        zk.create(entryFolder + "/dz-queue-entry", serialize(new GadgetMarker()), ZooDefs.Ids.OPEN_ACL_UNSAFE,
                CreateMode.PERSISTENT_SEQUENTIAL);
        queue.put(new FullReindexCommand());

        Assert.assertTrue(queue.poll(5, TimeUnit.SECONDS) instanceof FullReindexCommand);
        Assert.assertFalse("readObject of a disallowed class must never run", GadgetMarker.triggered);
        Assert.assertTrue("rejected entry should be removed from the queue", zk.getChildren(entryFolder, false).isEmpty());
    }

    @Test
    public void blockingTakeWaitsForAValidEntryAfterDiscardingRejectedOnes() throws Exception {
        ZookeeperDistributedQueue<Serializable> queue = solrQueue("blocking");
        zk.create(queue.getQueueEntryFolder() + "/dz-queue-entry", serialize(new GadgetMarker()), ZooDefs.Ids.OPEN_ACL_UNSAFE,
                CreateMode.PERSISTENT_SEQUENTIAL);

        Thread producer = new Thread(() -> {
            try {
                Thread.sleep(500);
                queue.put(new FullReindexCommand());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        producer.start();

        Assert.assertTrue(queue.take() instanceof FullReindexCommand);
        producer.join();
        Assert.assertFalse(GadgetMarker.triggered);
    }

    @Test
    public void disallowedClassNestedInsideAllowedCommandIsRejected() throws Exception {
        ZookeeperDistributedQueue<Serializable> queue = solrQueue("nested");
        SolrInputDocument doc = new SolrInputDocument();
        doc.addField("payload", new GadgetMarker());
        zk.create(queue.getQueueEntryFolder() + "/dz-queue-entry",
                serialize(new IncrementalUpdateCommand(Collections.singletonList(doc), null)),
                ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT_SEQUENTIAL);

        Assert.assertNull(queue.poll());
        Assert.assertFalse(GadgetMarker.triggered);
    }

    @Test
    public void queueWithoutExtraPatternsRejectsApplicationClasses() {
        ZookeeperDistributedQueue<Serializable> queue = new ZookeeperDistributedQueue<>("/default", zk);
        try {
            queue.deserialize(serialize(new FullReindexCommand()));
            Assert.fail("Expected the default filter to reject FullReindexCommand");
        } catch (ZookeeperDistributedQueue.DeserializationRejectedException expected) {
            Assert.assertTrue(expected.getCause() instanceof java.io.InvalidClassException);
        }
        Assert.assertEquals(42, queue.deserialize(serialize(42)));
        Assert.assertEquals("text", queue.deserialize(serialize("text")));
    }

    @Test
    public void customPatternsCannotBlockReadingQueueCapacityMetadata() {
        new ZookeeperDistributedQueue<>("/restricted", zk, 10, true, null, "!java.lang.*");
        ZookeeperDistributedQueue<Serializable> queue = new ZookeeperDistributedQueue<>("/restricted", zk, 10, true, null,
                "!java.lang.*");
        Assert.assertEquals(42, queue.deserialize(serialize(42)));
    }

    @Test
    public void customSolrUpdateCommandSubclassRoundTrips() throws Exception {
        ZookeeperDistributedQueue<Serializable> queue = solrQueue("custom");
        queue.put(new CustomCommand("abc"));

        CustomCommand command = (CustomCommand) queue.poll(5, TimeUnit.SECONDS);
        Assert.assertNotNull(command);
        Assert.assertEquals("abc", command.value);
    }

    @Test
    public void serialVersionMismatchIsNotTreatedAsRejectionAndEntryIsKept() throws Exception {
        ZookeeperDistributedQueue<Serializable> queue = solrQueue("suid");
        byte[] bytes = serialize(new FullReindexCommand());
        byte[] name = FullReindexCommand.class.getName().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int suidOffset = indexOf(bytes, name) + name.length;
        bytes[suidOffset + 7] ^= 0x7F;
        String entry = zk.create(queue.getQueueEntryFolder() + "/dz-queue-entry", bytes, ZooDefs.Ids.OPEN_ACL_UNSAFE,
                CreateMode.PERSISTENT_SEQUENTIAL);

        try {
            queue.poll();
            Assert.fail("Expected a serialVersionUID mismatch to surface as an error");
        } catch (DistributedBlockingQueue.DistributedQueueException expected) {
            Assert.assertFalse(expected instanceof ZookeeperDistributedQueue.DeserializationRejectedException);
        }
        Assert.assertNotNull("entry must not be discarded", zk.exists(entry, false));
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        throw new IllegalStateException("class name not found in stream");
    }

    @SuppressWarnings("unchecked")
    private ZookeeperDistributedQueue<Serializable> solrQueue(String name) {
        return (ZookeeperDistributedQueue<Serializable>) new DefaultSolrIndexQueueProvider() {
            @Override
            protected ZooKeeper getZookeeper() {
                return zk;
            }

            @Override
            public BlockingQueue<? super SolrUpdateCommand> createDistributedQueue(String queueName) {
                return super.createDistributedQueue(queueName);
            }
        }.createDistributedQueue(name);
    }

    private static byte[] serialize(Serializable obj) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream(); ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(obj);
            oos.flush();
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static class CustomCommand extends SolrUpdateCommand {
        private static final long serialVersionUID = 1L;
        private final String value;

        public CustomCommand(String value) {
            this.value = value;
        }
    }

    public static class GadgetMarker implements Serializable {
        private static final long serialVersionUID = 1L;
        static volatile boolean triggered;

        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            in.defaultReadObject();
            triggered = true;
        }
    }
}
