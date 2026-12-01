/*-
 * #%L
 * BroadleafCommerce Integration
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
package org.broadleafcommerce.core.order.dao;

import org.broadleafcommerce.common.site.domain.SiteImpl;
import org.broadleafcommerce.common.web.BroadleafRequestContext;
import org.broadleafcommerce.core.order.OrderDataProvider;
import org.broadleafcommerce.core.order.domain.Order;
import org.broadleafcommerce.profile.core.domain.Customer;
import org.broadleafcommerce.profile.core.service.CustomerService;
import org.broadleafcommerce.test.TestNGSiteIntegrationSetup;
import org.hibernate.Session;
import org.springframework.test.annotation.Rollback;
import org.springframework.transaction.annotation.Transactional;
import org.testng.annotations.Test;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;

import jakarta.annotation.Resource;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

public class OrderDaoTest extends TestNGSiteIntegrationSetup {

    String userName = new String();
    Long orderId;

    @Resource
    private OrderDao orderDao;

    @Resource
    private CustomerService customerService;

    @PersistenceContext(unitName = "blPU")
    private EntityManager em;


    @Test(groups = { "createOrder" }, dataProvider = "basicOrder", dataProviderClass = OrderDataProvider.class, dependsOnGroups = { "readCustomer", "createPhone" })
    @Rollback(false)
    @Transactional
    public void createOrder(Order order) {
        userName = "customer1";
        Customer customer = customerService.readCustomerByUsername(userName);
        assert order.getId() == null;
        order.setCustomer(customer);
        order = orderDao.save(order);
        assert order.getId() != null;
        orderId = order.getId();
    }

    @Test(groups = { "readOrder" }, dependsOnGroups = { "createOrder" })
    public void readOrderById() {
        Order result = orderDao.readOrderById(orderId);
        assert result != null;
    }

    @Test(groups = { "readOrder" }, dependsOnGroups = { "createOrder" })
    public void readOrderByIdReturnsNullForMissingOrUnsetId() {
        assert orderDao.readOrderById(-1L) == null;
        assert orderDao.readOrderById(null) == null;
    }

    @Test(groups = { "readOrder" }, dependsOnGroups = { "createOrder" })
    @Transactional
    public void readOrderByIdReusesManagedOrderWithoutFlushing() {
        Order order = orderDao.readOrderById(orderId);
        String pendingName = "pending-" + System.nanoTime();
        order.setName(pendingName);

        assert orderDao.readOrderById(orderId) == order;
        assert !pendingName.equals(readNameFromDatabase(orderId));

        Order refreshed = orderDao.readOrderById(orderId, true);
        assert pendingName.equals(refreshed.getName());
    }

    @Test(groups = { "readOrder" }, dependsOnGroups = { "createOrder" })
    @Transactional
    public void readOrderByIdIgnoresOrderRemovedInSession() {
        Order order = orderDao.create();
        order.setCustomer(customerService.readCustomerByUsername("customer1"));
        order = orderDao.save(order);
        Long id = order.getId();
        assert orderDao.readOrderById(id) == order;

        em.remove(order);
        assert orderDao.readOrderById(id) == null;
    }

    @Test(groups = { "readOrder" }, dependsOnGroups = { "createOrder" })
    @Transactional
    public void readOrderByIdQueriesWhenASiteIsSet() {
        Order order = orderDao.readOrderById(orderId);
        String pendingName = "site-" + System.nanoTime();
        order.setName(pendingName);

        BroadleafRequestContext existing = BroadleafRequestContext.getBroadleafRequestContext(false);
        BroadleafRequestContext brc = existing != null ? existing : BroadleafRequestContext.getBroadleafRequestContext();
        org.broadleafcommerce.common.site.domain.Site previousSite = brc.getNonPersistentSite();
        Boolean previousIgnoreSite = brc.getIgnoreSite();
        brc.setNonPersistentSite(new SiteImpl());
        brc.setIgnoreSite(false);
        try {
            assert orderDao.readOrderById(orderId) == order;
            assert pendingName.equals(readNameFromDatabase(orderId));
        } finally {
            brc.setNonPersistentSite(previousSite);
            brc.setIgnoreSite(previousIgnoreSite);
            if (existing == null) {
                BroadleafRequestContext.setBroadleafRequestContext(null);
            }
        }
    }

    private String readNameFromDatabase(Long id) {
        return em.unwrap(Session.class).doReturningWork(connection -> {
            try (PreparedStatement ps = connection.prepareStatement("SELECT NAME FROM BLC_ORDER WHERE ORDER_ID = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getString(1) : null;
                }
            }
        });
    }

    @Test(groups = { "readOrdersForCustomer" }, dependsOnGroups = { "readCustomer", "createOrder" })
    @Transactional
    public void readOrdersForCustomer() {
        userName = "customer1";
        Customer user = customerService.readCustomerByUsername(userName);
        List<Order> orders = orderDao.readOrdersForCustomer(user.getId());
        assert orders.size() > 0;
    }

    //FIXME: After the change to cascading the deletion on PaymentResponseItems, this test does not work but for a really
    //strange reason; the list of PaymentResponseItems is getting removed from the Hibernate session for some really weird
    //reason. This only occurs sometimes, so it is probably due to the somewhat random ordering that TestNG puts around tests
//    @Test(groups = {"deleteOrderForCustomer"}, dependsOnGroups = {"readOrder"})
//    @Transactional
//    public void deleteOrderForCustomer(){
//        Order order = orderDao.readOrderById(orderId);
//        assert order != null;
//        assert order.getId() != null;
//        orderDao.delete(order);
//    }
}
