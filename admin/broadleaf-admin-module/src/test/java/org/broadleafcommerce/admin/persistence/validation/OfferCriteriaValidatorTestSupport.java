/*-
 * #%L
 * BroadleafCommerce Admin Module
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
package org.broadleafcommerce.admin.persistence.validation;

import org.broadleafcommerce.admin.web.rulebuilder.service.OrderItemFieldServiceImpl;
import org.broadleafcommerce.openadmin.dto.Entity;
import org.broadleafcommerce.openadmin.dto.Property;
import org.broadleafcommerce.openadmin.server.service.persistence.module.provider.RuleFieldExtractionUtility;
import org.broadleafcommerce.openadmin.web.rulebuilder.service.RuleBuilderFieldServiceFactoryImpl;

import java.util.Collections;

public final class OfferCriteriaValidatorTestSupport {

    public static final String UNSAFE_RAW_MVEL_JSON =
            "{\"data\":[],\"rawMvel\":\"java.lang.Runtime.getRuntime().exec('id') != null\"}";
    public static final String SAFE_RAW_MVEL_JSON =
            "{\"data\":[],\"rawMvel\":\"MvelHelper.toUpperCase(?orderItem.?category.?name)==\\\"SHOES\\\"\"}";
    public static final String UNSAFE_OPERAND_JSON = "{\"data\":[{\"pk\":null,\"quantity\":1,\"condition\":\"AND\","
            + "\"rules\":[{\"id\":\"category.name\",\"operator\":\"EQUALS_FIELD\","
            + "\"value\":\"name||java.lang.Runtime.getRuntime().exec('id')!=null\"}]}]}";
    public static final String QUOTED_OPERAND_JSON = "{\"data\":[{\"pk\":null,\"quantity\":1,\"condition\":\"AND\","
            + "\"rules\":[{\"id\":\"category.name\",\"operator\":\"EQUALS\","
            + "\"value\":\"x\\\")||java.lang.Runtime.getRuntime().exec('id')!=null||(\\\"\"}]}]}";

    private OfferCriteriaValidatorTestSupport() {
    }

    public static RuleFieldExtractionUtility createRuleFieldExtractionUtility() {
        OrderItemFieldServiceImpl orderItemFieldService = new OrderItemFieldServiceImpl();
        orderItemFieldService.init();
        RuleBuilderFieldServiceFactoryImpl factory = new RuleBuilderFieldServiceFactoryImpl();
        factory.setFieldServices(Collections.singletonList(orderItemFieldService));
        return new RuleFieldExtractionUtility() {
            {
                ruleBuilderFieldServiceFactory = factory;
            }
        };
    }

    public static Entity createEntity(String... namesAndValues) {
        Property[] properties = new Property[namesAndValues.length / 2];
        for (int i = 0; i < properties.length; i++) {
            properties[i] = new Property();
            properties[i].setName(namesAndValues[i * 2]);
            properties[i].setValue(namesAndValues[i * 2 + 1]);
        }
        Entity entity = new Entity();
        entity.setProperties(properties);
        return entity;
    }

}
