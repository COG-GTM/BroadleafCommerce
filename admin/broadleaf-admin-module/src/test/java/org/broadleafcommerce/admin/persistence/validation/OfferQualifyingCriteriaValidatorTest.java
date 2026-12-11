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

import org.broadleafcommerce.openadmin.server.service.persistence.validation.PropertyValidationResult;

import junit.framework.TestCase;

public class OfferQualifyingCriteriaValidatorTest extends TestCase {

    private OfferQualifyingCriteriaValidator validator;

    @Override
    protected void setUp() {
        validator = new OfferQualifyingCriteriaValidator();
        validator.ruleFieldExtractionUtility = OfferCriteriaValidatorTestSupport.createRuleFieldExtractionUtility();
    }

    public void testUnsafeRawMvelIsRejected() {
        assertFalse(validate(OfferCriteriaValidatorTestSupport.UNSAFE_RAW_MVEL_JSON).isValid());
    }

    public void testOperandOutsideRuleBuilderGrammarIsRejected() {
        assertFalse(validate(OfferCriteriaValidatorTestSupport.UNSAFE_OPERAND_JSON).isValid());
    }

    public void testSafeRawMvelIsAccepted() {
        assertTrue(validate(OfferCriteriaValidatorTestSupport.SAFE_RAW_MVEL_JSON).isValid());
    }

    public void testQuotedOperandIsAccepted() {
        assertTrue(validate(OfferCriteriaValidatorTestSupport.QUOTED_OPERAND_JSON).isValid());
    }

    protected PropertyValidationResult validate(String criteriaJson) {
        return validator.validate(OfferCriteriaValidatorTestSupport.createEntity("embeddableAdvancedOffer.offerTemplate", OfferQualifyingCriteriaValidator.BOGO_TEMPLATE, "qualifyingItemCriteria", criteriaJson),
                null, null, null, null, "qualifyingItemCriteria", criteriaJson);
    }

}
