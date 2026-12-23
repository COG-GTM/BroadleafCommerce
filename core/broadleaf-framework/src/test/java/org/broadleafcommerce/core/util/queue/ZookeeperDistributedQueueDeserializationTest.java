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

import org.apache.zookeeper.CreateMode;
import org.apache.zookeeper.Watcher;
import org.apache.zookeeper.ZooDefs;
import org.apache.zookeeper.ZooKeeper;
import org.apache.zookeeper.server.ServerCnxnFactory;
import org.apache.zookeeper.server.ZooKeeperServer;
import org.apache.solr.common.SolrDocumentBase;
import org.apache.solr.common.SolrInputDocument;
import org.apache.solr.common.SolrInputField;
import org.broadleafcommerce.core.search.service.solr.indexer.IncrementalUpdateCommand;
import org.broadleafcommerce.core.search.service.solr.indexer.SiteReindexCommand;
import org.broadleafcommerce.core.search.service.solr.indexer.SolrUpdateCommand;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serial;
import java.io.Serializable;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ZookeeperDistributedQueueDeserializationTest {

    private static final AtomicBoolean PAYLOAD_READ_OBJECT_CALLED = new AtomicBoolean(false);

    private ZooKeeperServer server;
    private ServerCnxnFactory factory;
    private ZooKeeper zk;

    @Before
    public void startZookeeper() throws Exception {
        File dir = Files.createTempDirectory("zk-queue-test").toFile();
        server = new ZooKeeperServer(dir, dir, 2000);
        factory = ServerCnxnFactory.createFactory(new InetSocketAddress("127.0.0.1", 0), 60);
        factory.startup(server);
        CountDownLatch connected = new CountDownLatch(1);
        zk = new ZooKeeper("127.0.0.1:" + factory.getLocalPort(), 10000, event -> {
            if (event.getState() == Watcher.Event.KeeperState.SyncConnected) {
                connected.countDown();
            }
        });
        assertTrue("Could not connect to the embedded Zookeeper", connected.await(10, TimeUnit.SECONDS));
        PAYLOAD_READ_OBJECT_CALLED.set(false);
    }

    @After
    public void stopZookeeper() throws Exception {
        zk.close();
        factory.shutdown();
        server.shutdown();
    }

    @Test
    public void allowedCommandRoundTrips() {
        ZookeeperDistributedQueue<SolrUpdateCommand> queue = commandQueue();

        assertTrue(queue.offer(new SiteReindexCommand(5L)));

        assertEquals(new SiteReindexCommand(5L), queue.poll());
    }

    @Test
    public void incrementalUpdateWithDocumentsRoundTrips() {
        ZookeeperDistributedQueue<SolrUpdateCommand> queue = commandQueue();
        SolrInputDocument doc = new SolrInputDocument();
        doc.addField("id", "product-1");
        doc.addField("name", "Hot Sauce");
        doc.addField("price", 4.99d);
        doc.addField("tags", Arrays.asList("spicy", "sauce"));
        doc.addField("created", new Date(0L));

        assertTrue(queue.offer(new IncrementalUpdateCommand(List.of(doc), List.of("id:product-2"))));

        IncrementalUpdateCommand read = (IncrementalUpdateCommand) queue.poll();
        assertEquals("product-1", read.getSolrInputDocuments().get(0).getFieldValue("id"));
        assertEquals(List.of("spicy", "sauce"), new ArrayList<>(read.getSolrInputDocuments().get(0).getFieldValues("tags")));
        assertEquals(List.of("id:product-2"), read.getDeleteQueries());
    }

    @Test
    public void malformedEntryIsDiscardedAndLaterEntriesAreRead() throws Exception {
        ZookeeperDistributedQueue<SolrUpdateCommand> queue = commandQueue();
        zk.create(queue.getQueueEntryFolder() + "/dz-queue-entry", new byte[] {1, 2, 3, 4},
                ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT_SEQUENTIAL);
        assertTrue(queue.offer(new SiteReindexCommand(9L)));

        assertTrue(queue.poll() instanceof SiteReindexCommand);
        assertTrue(zk.getChildren(queue.getQueueEntryFolder(), false).isEmpty());
    }

    @Test
    public void timedPollWaitsWhenOnlyPoisonedEntriesExist() throws Exception {
        ZookeeperDistributedQueue<SolrUpdateCommand> queue = commandQueue();
        zk.create(queue.getQueueEntryFolder() + "/dz-queue-entry", toBytes(new UnexpectedPayload("malicious")),
                ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT_SEQUENTIAL);

        long start = System.currentTimeMillis();
        assertNull(queue.poll(500L, TimeUnit.MILLISECONDS));

        assertTrue("poll returned before its timeout", System.currentTimeMillis() - start >= 450L);
        assertFalse(PAYLOAD_READ_OBJECT_CALLED.get());
    }

    @Test
    public void defaultQueueAllowsJdkValueTypes() {
        ZookeeperDistributedQueue<Serializable> queue = new ZookeeperDistributedQueue<>(uniquePath(), zk);

        assertTrue(queue.offer(42L));
        assertTrue(queue.offer("value"));

        assertEquals(42L, queue.poll());
        assertEquals("value", queue.poll());
    }

    @Test
    public void poisonedZnodeIsDiscardedWithoutRunningItsReadObject() throws Exception {
        ZookeeperDistributedQueue<SolrUpdateCommand> queue = commandQueue();
        zk.create(queue.getQueueEntryFolder() + "/dz-queue-entry", toBytes(new UnexpectedPayload("malicious")),
                ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT_SEQUENTIAL);
        assertTrue(queue.offer(new SiteReindexCommand(7L)));

        assertEquals(new SiteReindexCommand(7L), queue.poll());

        assertFalse("The rejected class must never be instantiated", PAYLOAD_READ_OBJECT_CALLED.get());
        assertTrue("The poisoned znode should be removed", zk.getChildren(queue.getQueueEntryFolder(), false).isEmpty());
        assertNull(queue.poll());
    }

    @Test
    public void nonAllowedEntryIsRejectedOnOffer() {
        ZookeeperDistributedQueue<Serializable> queue = new ZookeeperDistributedQueue<>(uniquePath(), zk);

        try {
            queue.offer(new UnexpectedPayload("value"));
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getCause() instanceof ZookeeperDistributedQueue.RejectedQueueEntryException);
        }

        assertEquals(0, queue.size());
    }

    @Test
    public void oversizedArrayIsRejected() {
        ZookeeperDistributedQueue<Serializable> queue = new ZookeeperDistributedQueue<>(uniquePath(), zk);

        try {
            queue.offer(new Long[2_000_000]);
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getCause() instanceof ZookeeperDistributedQueue.RejectedQueueEntryException);
        }
    }

    @Test
    public void largeByteArrayWithinByteLimitRoundTrips() {
        ZookeeperDistributedQueue<Serializable> queue = new ZookeeperDistributedQueue<>(uniquePath(), zk);
        byte[] data = new byte[512 * 1024];
        data[data.length - 1] = 7;

        assertTrue(queue.offer(data));

        assertTrue(Arrays.equals(data, (byte[]) queue.poll()));
    }

    @Test
    public void nCopiesListIsRejectedOnOffer() {
        ZookeeperDistributedQueue<SolrUpdateCommand> queue = commandQueue();

        try {
            queue.offer(new IncrementalUpdateCommand(List.of(), Collections.nCopies(Integer.MAX_VALUE, "id:*")));
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getCause() instanceof ZookeeperDistributedQueue.RejectedQueueEntryException);
        }
    }

    @Test
    public void selfReferencingCollectionIsDiscarded() throws Exception {
        ZookeeperDistributedQueue<Serializable> queue = new ZookeeperDistributedQueue<>(uniquePath(), zk);
        HashSet<Object> set = new HashSet<>();
        ArrayList<Object> list = new ArrayList<>();
        set.add(list);
        list.add(list);
        zk.create(queue.getQueueEntryFolder() + "/dz-queue-entry", toBytes(set),
                ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT_SEQUENTIAL);
        assertTrue(queue.offer("after"));

        assertEquals("after", queue.poll());
        assertTrue(zk.getChildren(queue.getQueueEntryFolder(), false).isEmpty());
    }

    @Test(expected = IllegalArgumentException.class)
    public void serializableIsNotAcceptedAsAnAllowedType() {
        new ZookeeperDistributedQueue<>(uniquePath(), zk, 10, true, null, List.of(Serializable.class));
    }

    private ZookeeperDistributedQueue<SolrUpdateCommand> commandQueue() {
        return new ZookeeperDistributedQueue<>(uniquePath(), zk, 10, true, null,
                List.of(SolrUpdateCommand.class, SolrDocumentBase.class, SolrInputField.class));
    }

    private static String uniquePath() {
        return "/test-" + UUID.randomUUID();
    }

    private static byte[] toBytes(Serializable obj) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(obj);
        }
        return baos.toByteArray();
    }

    static class UnexpectedPayload implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        private final String value;

        UnexpectedPayload(String value) {
            this.value = value;
        }

        @Serial
        private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
            PAYLOAD_READ_OBJECT_CALLED.set(true);
            in.defaultReadObject();
        }

    }

}
