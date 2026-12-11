/*-
 * #%L
 * BroadleafCommerce Common Libraries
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
package org.broadleafcommerce.test.common.rule;

import org.apache.commons.exec.CommandLine;
import org.apache.commons.exec.DefaultExecutor;
import org.apache.commons.exec.Executor;
import org.apache.commons.exec.PumpStreamHandler;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.broadleafcommerce.common.RequestDTO;
import org.broadleafcommerce.common.RequestDTOImpl;
import org.broadleafcommerce.common.locale.domain.Locale;
import org.broadleafcommerce.common.locale.domain.LocaleImpl;
import org.broadleafcommerce.common.rule.MvelHelper;
import org.broadleafcommerce.common.rule.MvelRuleSandbox;
import org.broadleafcommerce.common.web.BroadleafRequestContext;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import junit.framework.TestCase;

public class MvelHelperTest extends TestCase {

    private static final Log LOG = LogFactory.getLog(MvelHelperTest.class);

    /**
     * Test that a blank rule is true.
     */
    public void testBlankRule() {
        boolean result = MvelHelper.evaluateRule("", null);
        assertTrue(result);
    }

    /**
     * Test that a null rule is true.
     */
    public void testNullRule() {
        boolean result = MvelHelper.evaluateRule(null, null);
        assertTrue(result);
    }

    /**
     * Test rule with parse errors
     */
    public void testRuleWithParseErrors() {
        MvelHelper.setTestMode(true);
        boolean result = MvelHelper.evaluateRule("BadFunction(xyz)", null);
        boolean unbalanced = MvelHelper.evaluateRule("((1 == 1)", null, new HashMap<>());
        MvelHelper.setTestMode(false);
        assertFalse(result);
        assertFalse(unbalanced);
    }

    /**
     * Test rule that evaluates to true
     */
    public void testRuleThatEvaluatesToTrue() {
        // Locale used as an illustrative domain class only.  Any object could have been used.
        Locale testLocale = new LocaleImpl();
        testLocale.setLocaleCode("US");

        Map<String, Object> parameters = new HashMap<>();
        parameters.put("locale", testLocale);

        boolean result = MvelHelper.evaluateRule("locale.localeCode == 'US'", parameters);
        assertTrue(result);
    }

    /**
     * Test rule that evaluates to true
     */
    public void testRuleThatEvaluatesToFalse() {
        // Locale used as an illustrative domain class only.  Any object could have been used.
        Locale testLocale = new LocaleImpl();
        testLocale.setLocaleCode("GB");

        Map<String, Object> parameters = new HashMap<>();
        parameters.put("locale", testLocale);

        boolean result = MvelHelper.evaluateRule("locale.localeCode == 'US'", parameters);
        assertFalse(result);
    }

    /**
     * Stored rules must not be able to reach arbitrary classes, reflection, object creation or the MVEL engine.
     */
    public void testRuleCannotEscapeSandbox() {
        Locale testLocale = new LocaleImpl();
        testLocale.setLocaleCode("US");
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("locale", testLocale);

        String[] maliciousRules = new String[]{
                "java.lang.System.getProperty(\"java.version\") != null",
                "Runtime.getRuntime() != null",
                "MVEL.eval(\"1 == 1\")",
                "locale.getClass().getName() != null",
                "locale.class.name != null",
                "new java.util.ArrayList() != null",
                "Thread.currentThread() != null",
                "(locale.localeCode = \"FR\") != null",
                "MvelHelper.evaluateRule(\"true\", null)",
                "locale.removeAllTranslations() == null",
                "locale.addTranslation(\"x\") == null",
                "locale.clearCache() == null",
                "StringUtils.repeat(\"x\", 1000000000).isEmpty()",
                "StringUtils.leftPad(\"x\", 1000000000).isEmpty()",
                "\"x\".repeat(1000000000).isEmpty()"
        };
        MvelHelper.setTestMode(true);
        try {
            for (String rule : maliciousRules) {
                assertFalse(rule, MvelHelper.evaluateRule(rule, parameters));
            }
        } finally {
            MvelHelper.setTestMode(false);
        }
        assertEquals("US", testLocale.getLocaleCode());
    }

    /**
     * Rule builder output, including legacy case-insensitive rules, still evaluates under the sandbox.
     */
    public void testRuleBuilderExpressionsStillEvaluate() {
        Locale testLocale = new LocaleImpl();
        testLocale.setLocaleCode("us");
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("locale", testLocale);

        assertTrue(MvelHelper.evaluateRule("MvelHelper.toUpperCase(?locale.?localeCode)==MvelHelper.toUpperCase(\"US\")",
                parameters));
        assertTrue(MvelHelper.evaluateRule("MVEL.eval(\"toUpperCase()\", locale.localeCode) == \"US\"", parameters));
        assertTrue(MvelHelper.evaluateRule("org.apache.commons.lang3.StringUtils.contains(?locale.?localeCode,\"u\")",
                parameters));
        assertTrue(MvelHelper.evaluateRule("CollectionUtils.intersection(?locale.?localeCode,[\"us\", \"fr\"]).size()>0",
                parameters));
        assertTrue(MvelHelper.evaluateRule("java.text.DateFormat.getDateTimeInstance(3,3) != null", parameters));
    }

    /**
     * Save-time validation must accept the legacy upper case helper that evaluation rewrites.
     */
    public void testSandboxAcceptsLegacyUpperCaseHelper() {
        assertNull(MvelRuleSandbox.findViolation("MVEL.eval(\"toUpperCase()\",discreteOrderItem.?sku.?name)==\"ABC\"",
                MvelRuleSandbox.DEFAULT_ALLOWED_TYPES, null));
        assertNotNull(MvelRuleSandbox.findViolation("MVEL.eval(\"1==1\")", MvelRuleSandbox.DEFAULT_ALLOWED_TYPES, null));
    }

    /**
     * Collection operands containing "$", "\\" or escaped quotes must stay literal values.
     */
    public void testCollectionOperandSpecialCharactersStayLiteral() {
        Locale testLocale = new LocaleImpl();
        testLocale.setLocaleCode("u$s");
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("locale", testLocale);
        assertTrue(MvelHelper.evaluateRule(
                "CollectionUtils.intersection(?locale.?localeCode,[\"u$s\", \"a\\\"b\"]).size()>0", parameters));

        testLocale.setLocaleCode("a\"b");
        assertTrue(MvelHelper.evaluateRule(
                "CollectionUtils.intersection(?locale.?localeCode,[\"u$s\", \"a\\\"b\"]).size()>0", parameters));
    }

    /**
     * Tests MVEL syntax for accessing request property map values.   
     */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    public void testRequestMapProperty() {
        BroadleafRequestContext.setBroadleafRequestContext(new BroadleafRequestContext());
        RequestDTO dto = new RequestDTOImpl();
        dto.getProperties().put("blcSearchTerm", "hot");

        Map parameters = new HashMap();
        parameters.put("request", dto);

        // If the "key" property doesn't contain an underscore, the expression returns true
        boolean result = MvelHelper.evaluateRule("request.properties['blcSearchTerm'] == 'hot'", parameters);
        assertTrue(result);
    }

    /**
     * Confirms MVEL failure for special overloaded method case.
     * </p>
     * During compilation, if an mvel expression contains a method calls with params, mvel will attempt to identify a perfect
     * method signature match based on the types of the params. However, if the method is overloaded and one or more of
     * the params are null, mvel will not be able to 100% identify the right method version if the overloaded methods
     * have the same quantity of params and have type overlap. Take this example:
     * </p>
     * {@code SelectizeCollectionUtils#intersection(String param, Iterable param2);}
     * {@code SelectizeCollectionUtils#intersection(Iterable param, Iterable param2);}
     * </p>
     * If a rule is executed calling the intersection method and a null is passed in for the first parameter, mvel will
     * not know which method to pick, so it will end up picking one of them. This has proven to be undetermined at runtime,
     * which has made the problem even harder to identify. Furthermore, once the choice is made during compilation,
     * that compiled expression will utilize the "incorrect" choice going forward, which will cause the expression to
     * fail, even when neither param is null. In fact, in the case above, mvel will "coerce" the first param Iterable
     * instance into a String (i.e. flatten the list representation into a comma delimited String) in order to continue
     * calling the method identified during compilation. This causes the expression to permanently be in an incorrect
     * state from which it will never recover.
     */
    public void testMvelMethodOverloadFailureCase() throws IOException {
        //Test multiple iterations to make sure we hit the undetermined ordering case we need to confirm
        String output = "";
        for (int j = 0; j < 100; j++) {
            output = executeExternalJavaProcess(MvelOverloadFailureReproduction.class);
            boolean result = Boolean.parseBoolean(output.trim());
            if (result) {
                //We found the case. Exit the loop, since we don't need to try anymore.
                break;
            }
        }
        assertEquals("true", output);
    }

    /**
     * Confirms repeated success for method overload workaround in SelectizeCollectionUtils
     * </p>
     * See {@link #testMvelMethodOverloadFailureCase()} for a more complete description of the problem case.
     */
    public void testMvelMethodOverloadWorkaroundCase() throws IOException {
        //Test multiple iterations to make sure we no longer fail at all
        for (int j = 0; j < 20; j++) {
            String output = executeExternalJavaProcess(MvelOverloadWorkaroundReproduction.class);
            assertEquals("true", output);
        }
    }

    protected String executeExternalJavaProcess(Class<?> mainClass) throws IOException {
        String classpath = MvelTestUtils.getClassPath();
        
        //See javadoc on MvelOverloadFailureReproduction for description of why we need to execute the test in a new JVM
        CommandLine cmdLine = new CommandLine("java");
        cmdLine.addArgument("-cp");
        cmdLine.addArgument(classpath, true);
        cmdLine.addArgument(mainClass.getName());

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        Executor executor = new DefaultExecutor();
        executor.setStreamHandler(new PumpStreamHandler(baos));
        try {
            executor.execute(cmdLine, new HashMap<>());
        } catch (IOException e) {
            throw new IOException(baos.toString());
        }
        return baos.toString();
    }
}
