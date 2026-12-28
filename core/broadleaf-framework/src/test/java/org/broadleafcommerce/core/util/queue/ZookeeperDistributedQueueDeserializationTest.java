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
import org.broadleafcommerce.core.search.service.solr.indexer.FullReindexCommand;
import org.broadleafcommerce.core.search.service.solr.indexer.IncrementalUpdateCommand;
import org.broadleafcommerce.core.util.queue.DistributedBlockingQueue.DistributedQueueException;
import org.easymock.EasyMock;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.io.InvalidClassException;
import java.io.ObjectInputStream;
import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.Vector;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Regression tests for CWE-502: {@link ZookeeperDistributedQueue#deserialize(byte[])} must only instantiate allow-listed classes.
 */
public class ZookeeperDistributedQueueDeserializationTest {

    private ZookeeperDistributedQueue<Serializable> queue;

    @Before
    @SuppressWarnings("unchecked")
    public void setUp() {
        Gadget.readObjectInvoked = false;
        queue = EasyMock.partialMockBuilder(ZookeeperDistributedQueue.class).createMock();
    }

    @Test
    public void roundTripsQueueSizeEntry() {
        Assert.assertEquals(42, queue.deserialize(queue.serialize(42)));
    }

    @Test
    public void roundTripsSolrUpdateCommands() {
        SolrInputDocument doc = new SolrInputDocument();
        doc.addField("id", "product-1");
        doc.addField("price", new BigDecimal("19.99"));
        doc.addField("productId", 1L);
        doc.addField("active", Boolean.TRUE);
        doc.addField("activeStartDate", new Date(0L));
        doc.addField("category", Arrays.asList("shoes", "sale"));
        SolrInputDocument child = new SolrInputDocument();
        child.addField("id", "sku-1");
        doc.addChildDocument(child);

        IncrementalUpdateCommand command = new IncrementalUpdateCommand(
                new ArrayList<>(Collections.singletonList(doc)), Collections.singletonList("id:product-2"));
        IncrementalUpdateCommand result = (IncrementalUpdateCommand) queue.deserialize(queue.serialize(command));

        SolrInputDocument resultDoc = result.getSolrInputDocuments().get(0);
        Assert.assertEquals("product-1", resultDoc.getFieldValue("id"));
        Assert.assertEquals(new BigDecimal("19.99"), resultDoc.getFieldValue("price"));
        Assert.assertEquals(Arrays.asList("shoes", "sale"), new ArrayList<>(resultDoc.getFieldValues("category")));
        Assert.assertEquals("sku-1", resultDoc.getChildDocuments().get(0).getFieldValue("id"));
        Assert.assertEquals(Collections.singletonList("id:product-2"), result.getDeleteQueries());

        Assert.assertTrue(queue.deserialize(queue.serialize(new FullReindexCommand())) instanceof FullReindexCommand);
    }

    @Test
    public void roundTripsImmutableCollections() {
        IncrementalUpdateCommand command = new IncrementalUpdateCommand(List.of(new SolrInputDocument()), List.of("id:1", "id:2", "id:3"));
        IncrementalUpdateCommand result = (IncrementalUpdateCommand) queue.deserialize(queue.serialize(command));
        Assert.assertEquals(1, result.getSolrInputDocuments().size());
        Assert.assertEquals(List.of("id:1", "id:2", "id:3"), result.getDeleteQueries());

        Assert.assertEquals(List.of(), queue.deserialize(queue.serialize((Serializable) List.of())));
        Assert.assertEquals(Set.of("a", "b", "c"), queue.deserialize(queue.serialize((Serializable) Set.of("a", "b", "c"))));
        Assert.assertEquals(Set.of("a"), queue.deserialize(queue.serialize((Serializable) Set.of("a"))));
        Assert.assertEquals(Map.of("k", "v"), queue.deserialize(queue.serialize((Serializable) Map.of("k", "v"))));
        Assert.assertEquals(Map.of("k1", "v1", "k2", "v2"), queue.deserialize(queue.serialize((Serializable) Map.of("k1", "v1", "k2", "v2"))));
    }

    @Test
    public void rejectsGadgetWithoutRunningReadObject() {
        assertRejected(queue.serialize(new Gadget()));
        Assert.assertFalse("Gadget.readObject must never run", Gadget.readObjectInvoked);
    }

    @Test
    public void rejectsGadgetNestedInAllowedCollection() {
        ArrayList<Object> list = new ArrayList<>();
        list.add("harmless");
        list.add(new Gadget());
        assertRejected(queue.serialize(list));

        HashMap<String, Object> map = new HashMap<>();
        map.put("payload", new Gadget());
        assertRejected(queue.serialize(map));
        Assert.assertFalse("Gadget.readObject must never run", Gadget.readObjectInvoked);
    }

    @Test
    public void rejectsNonAllowlistedJdkGadgetCarrier() {
        PriorityQueue<String> priorityQueue = new PriorityQueue<>();
        priorityQueue.add("a");
        assertRejected(queue.serialize(priorityQueue));
    }

    @Test
    public void rejectsExcessivelyDeepGraph() {
        List<Object> root = new ArrayList<>();
        List<Object> current = root;
        for (int i = 0; i < 100; i++) {
            List<Object> next = new ArrayList<>();
            current.add(next);
            current = next;
        }
        assertRejected(queue.serialize((Serializable) root));
    }

    @Test(timeout = 10000)
    public void rejectsNestedHashSetBombBeforeExhaustingCpu() {
        Set<Object> root = new HashSet<>();
        Set<Object> s1 = root;
        Set<Object> s2 = new HashSet<>();
        for (int i = 0; i < 30; i++) {
            Set<Object> t1 = new HashSet<>();
            Set<Object> t2 = new HashSet<>();
            t1.add("x");
            s1.add(t1);
            s1.add(t2);
            s2.add(t1);
            s2.add(t2);
            s1 = t1;
            s2 = t2;
        }
        assertRejected(queue.serialize((Serializable) root));
    }

    @Test
    public void subclassCanExtendAllowlist() {
        ZookeeperDistributedQueue<Serializable> extended = EasyMock.partialMockBuilder(ZookeeperDistributedQueue.class)
                .addMockedMethod("getDeserializationFilterPattern")
                .createMock();
        EasyMock.expect(extended.getDeserializationFilterPattern())
                .andReturn(Allowed.class.getName() + ";" + ZookeeperDistributedQueue.DEFAULT_DESERIALIZATION_FILTER_PATTERN);
        EasyMock.replay(extended);

        Assert.assertTrue(extended.deserialize(extended.serialize(new Allowed())) instanceof Allowed);
    }

    @Test
    public void roundTripsOtherStandardListImplementations() {
        List<String> deleteQueries = Collections.synchronizedList(new ArrayList<>(List.of("id:1")));
        IncrementalUpdateCommand command = new IncrementalUpdateCommand(new Vector<>(List.of(new SolrInputDocument())), deleteQueries);
        IncrementalUpdateCommand result = (IncrementalUpdateCommand) queue.deserialize(queue.serialize(command));
        Assert.assertEquals(1, result.getSolrInputDocuments().size());
        Assert.assertEquals(List.of("id:1"), result.getDeleteQueries());

        CopyOnWriteArrayList<String> copyOnWrite = new CopyOnWriteArrayList<>(List.of("a"));
        Assert.assertEquals(copyOnWrite, queue.deserialize(queue.serialize(copyOnWrite)));
    }

    @Test
    public void nullOverridePatternFallsBackToDefault() {
        ZookeeperDistributedQueue<Serializable> overridden = EasyMock.partialMockBuilder(ZookeeperDistributedQueue.class)
                .addMockedMethod("getDeserializationFilterPattern")
                .createMock();
        EasyMock.expect(overridden.getDeserializationFilterPattern()).andReturn(null).anyTimes();
        EasyMock.replay(overridden);
        queue = overridden;

        Assert.assertEquals(Integer.valueOf(100), queue.deserialize(queue.serialize(100)));
        assertRejected(queue.serialize(new Gadget()));
        Assert.assertFalse("Gadget.readObject must never run", Gadget.readObjectInvoked);
    }

    @Test
    public void overrideWithoutRejectAllStillRejectsUnlistedClasses() {
        for (String pattern : new String[] {"", Allowed.class.getName()}) {
            ZookeeperDistributedQueue<Serializable> overridden = EasyMock.partialMockBuilder(ZookeeperDistributedQueue.class)
                    .addMockedMethod("getDeserializationFilterPattern")
                    .createMock();
            EasyMock.expect(overridden.getDeserializationFilterPattern()).andReturn(pattern).anyTimes();
            EasyMock.replay(overridden);
            queue = overridden;

            assertRejected(queue.serialize(new Gadget()));
        }
        Assert.assertFalse("Gadget.readObject must never run", Gadget.readObjectInvoked);
    }

    private void assertRejected(byte[] payload) {
        try {
            queue.deserialize(payload);
            Assert.fail("Expected the deserialization filter to reject the payload");
        } catch (DistributedQueueException e) {
            Assert.assertTrue("Expected an InvalidClassException from the filter but got " + e.getCause(),
                    e.getCause() instanceof InvalidClassException);
            Assert.assertTrue(e.getCause().getMessage(), e.getCause().getMessage().contains("REJECTED"));
        }
    }

    public static class Gadget implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        static volatile boolean readObjectInvoked;

        @Serial
        private void readObject(ObjectInputStream in) throws Exception {
            readObjectInvoked = true;
            in.defaultReadObject();
        }
    }

    public static class Allowed implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;
    }
}
