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
package org.broadleafcommerce.core.offer.service.processor;

import org.broadleafcommerce.common.rule.MvelHelper;

import java.util.HashMap;
import java.util.Map;

import junit.framework.TestCase;

/**
 * Offer rules are evaluated through {@link AbstractBaseProcessor#executeExpression(String, Map)} and must stay inside
 * the MVEL rule sandbox.
 */
public class AbstractBaseProcessorExpressionTest extends TestCase {

    private final AbstractBaseProcessor processor = new OrderOfferProcessorImpl(null);

    public void testOfferRuleCannotEscapeSandbox() {
        Map<String, Object> vars = new HashMap<>();
        vars.put("discreteOrderItem", new HashMap<>());
        MvelHelper.setTestMode(true);
        try {
            assertFalse(processor.executeExpression(
                    "java.lang.System.getProperty(\"java.version\") != null", vars));
            assertFalse(processor.executeExpression("Runtime.getRuntime() != null", vars));
            assertFalse(processor.executeExpression("OfferType.getClass().getClassLoader() != null", vars));
            assertFalse(processor.executeExpression("MVEL.eval(\"1 == 1\")", vars));
        } finally {
            MvelHelper.setTestMode(false);
        }
    }

    public void testOfferRuleCanUseOfferImports() {
        Map<String, Object> vars = new HashMap<>();
        assertTrue(processor.executeExpression("OfferType.ORDER_ITEM.type == \"ORDER_ITEM\"", vars));
        assertTrue(processor.executeExpression("FulfillmentType.PHYSICAL_SHIP.type == \"PHYSICAL_SHIP\"", vars));
    }

}
