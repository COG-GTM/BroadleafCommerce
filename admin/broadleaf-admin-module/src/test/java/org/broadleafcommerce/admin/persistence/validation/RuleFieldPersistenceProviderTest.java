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

import org.broadleafcommerce.common.presentation.RuleIdentifier;
import org.broadleafcommerce.common.rule.MvelHelper;
import org.broadleafcommerce.openadmin.server.service.persistence.module.provider.RuleFieldExtractionUtility;
import org.broadleafcommerce.openadmin.server.service.persistence.module.provider.RuleFieldPersistenceProvider;
import org.broadleafcommerce.openadmin.web.rulebuilder.DataDTOToMVELTranslator;
import org.broadleafcommerce.openadmin.web.rulebuilder.MVELTranslationException;
import org.broadleafcommerce.openadmin.web.rulebuilder.dto.DataDTO;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import junit.framework.TestCase;

public class RuleFieldPersistenceProviderTest extends TestCase {

    /**
     * The persisted quantity rule must keep the escaping produced by the translator, so a quoted operand stays a literal.
     */
    public void testPersistedQuantityRuleKeepsOperandEscapes() throws MVELTranslationException {
        RuleFieldExtractionUtility utility = OfferCriteriaValidatorTestSupport.createRuleFieldExtractionUtility();
        DataDTO dto = utility.convertJsonToDataWrapper(OfferCriteriaValidatorTestSupport.QUOTED_OPERAND_JSON)
                .getData().get(0);
        String entityKey = RuleIdentifier.ENTITY_KEY_MAP.get(RuleIdentifier.ORDERITEM);
        var provider = new RuleFieldPersistenceProvider() {
            {
                ruleFieldExtractionUtility = utility;
            }

            String persistedRule() throws MVELTranslationException {
                return clearMvelString(new DataDTOToMVELTranslator(), entityKey, RuleIdentifier.ORDERITEM, dto);
            }
        };

        Map<String, Object> vars = new HashMap<>();
        vars.put(entityKey, Collections.singletonMap("category",
                Collections.singletonMap("name", "x\")||java.lang.Runtime.getRuntime().exec('id')!=null||(\"")));
        assertTrue(MvelHelper.evaluateRule(provider.persistedRule(), vars));
    }

}
