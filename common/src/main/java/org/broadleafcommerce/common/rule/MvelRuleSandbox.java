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
package org.broadleafcommerce.common.rule;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Lexical allowlist for stored MVEL rules. Rules are only allowed to read properties and call non-mutating methods on
 * the rule parameters and on an allowlist of helper types. Object creation, assignments, blocks, comments,
 * reflection, class loading, process/thread access, package-qualified type references and any type outside the
 * allowlist are rejected before the rule is ever compiled.
 */
public final class MvelRuleSandbox {

    /**
     * Types that every rule may reference by simple name.
     */
    public static final Set<String> DEFAULT_ALLOWED_TYPES = Set.of(
            "MvelHelper", "CollectionUtils", "StringUtils", "DateFormat", "String", "Math", "Integer", "Long", "Double", "Float", "Short", "Byte",
            "Boolean", "Character");

    private static final Set<String> BLOCKED_KEYWORDS = Set.of(
            "new", "def", "function", "import", "import_static", "var", "foreach", "for", "while", "until", "do",
            "with", "assert", "return", "proto", "switch", "stacklang", "class", "macro");

    private static final Set<String> BLOCKED_MEMBERS = Set.of(
            "getClass", "forName", "getRuntime", "exec", "invoke", "newInstance", "getMethod", "getMethods",
            "getDeclaredMethod", "getDeclaredMethods", "getField", "getFields", "getDeclaredField", "getDeclaredFields",
            "getConstructor", "getConstructors", "getDeclaredConstructor", "getDeclaredConstructors",
            "getClassLoader", "getContextClassLoader", "getSystemClassLoader", "loadClass", "defineClass",
            "getProtectionDomain", "setAccessible", "getModule", "currentThread", "getenv", "getSecurityManager",
            "exit", "halt", "start", "wait", "notify", "notifyAll", "finalize", "eval", "compileExpression",
            "executeExpression", "evaluateRule", "setTestMode", "getInteger", "getLong", "getBoolean",
            "getHibernateLazyInitializer", "getSession", "unwrap", "getEntityManager", "getApplicationContext",
            "getBean", "getServletContext", "getRequestDispatcher", "lookup", "add", "addAll", "remove", "removeAll", "removeIf", "retainAll", "clear", "put",
            "putAll", "putIfAbsent", "replaceAll", "compute", "computeIfAbsent", "computeIfPresent", "merge",
            "persist", "flush", "delete", "save", "set", "repeat", "leftPad", "rightPad", "center");

    /**
     * The rule builder emits fully qualified calls to commons-lang3 StringUtils (see DataDTOToMVELTranslator) and legacy
     * rules use java.text.DateFormat; both are otherwise identical to the allowlisted simple name imports.
     */
    private static final Pattern ALLOWED_QUALIFIED_TYPE = Pattern.compile(
            "(?<![A-Za-z0-9_$.])(?:org\\.apache\\.commons\\.lang3|java\\.text)\\.(StringUtils|DateFormat)(?=\\s*\\.)");
    /**
     * Legacy rule builder output for upper casing, rewritten to MvelHelper.toUpperCase before evaluation.
     */
    public static final Pattern LEGACY_UPPER_CASE = Pattern.compile("MVEL\\.eval\\(\\s*\"toUpperCase\\(\\)\"\\s*,\\s*");
    private static final Pattern MUTATOR = Pattern.compile(
            "^(set|add|remove|clear|put|delete|update|create|save|persist|merge|reset|assign|apply|increment|decrement|"
                    + "finalize|move|replace|register|unregister|refresh|detach|evict|execute|run|call|submit|send)"
                    + "[A-Z_$0-9].*");
    private static final Pattern COMPARISON_OPERATOR_RUN = Pattern.compile("^(==|!=|<=|>=|~=)[-+!~]*$");
    private static final String OPERATOR_CHARS = "=!<>&|+-*/%^~";
    private static final String STRUCTURAL_CHARS = ".,()[]?:";
    private static final String IDENTIFIER_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_$";

    private MvelRuleSandbox() {
    }

    /**
     * @param expression     the MVEL expression exactly as it will be compiled
     * @param allowedTypes   type names (imports) the expression may reference by simple name
     * @param variableNames  names of the variables passed to the expression
     * @return a description of the first construct that is outside the allowlist, or null if the expression is allowed
     */
    public static String findViolation(
            String expression,
            Collection<String> allowedTypes,
            Collection<String> variableNames
    ) {
        if (expression == null) {
            return null;
        }
        Collection<String> types = allowedTypes == null ? Collections.emptySet() : allowedTypes;
        Collection<String> variables = variableNames == null ? Collections.emptySet() : variableNames;
        expression = LEGACY_UPPER_CASE.matcher(expression).replaceAll("MvelHelper.toUpperCase(");
        expression = ALLOWED_QUALIFIED_TYPE.matcher(expression).replaceAll("$1");
        int length = expression.length();
        boolean packageLikeChain = false;
        int i = 0;
        while (i < length) {
            char c = expression.charAt(i);
            if (c == '"' || c == '\'') {
                int end = i + 1;
                while (end < length && expression.charAt(end) != c) {
                    if (expression.charAt(end) == '\\') {
                        end++;
                    }
                    end++;
                }
                if (end >= length) {
                    return "Unterminated string literal";
                }
                packageLikeChain = false;
                i = end + 1;
            } else if (c > 127) {
                return "Non-ASCII character outside of a string literal";
            } else if (Character.isWhitespace(c)) {
                i++;
            } else if (Character.isDigit(c)) {
                int end = i + 1;
                while (end < length && (IDENTIFIER_CHARS.indexOf(expression.charAt(end)) >= 0
                        || (expression.charAt(end) == '.' && end + 1 < length
                        && Character.isDigit(expression.charAt(end + 1))))) {
                    end++;
                }
                packageLikeChain = false;
                i = end;
            } else if (IDENTIFIER_CHARS.indexOf(c) >= 0) {
                int end = i + 1;
                while (end < length && IDENTIFIER_CHARS.indexOf(expression.charAt(end)) >= 0) {
                    end++;
                }
                String identifier = expression.substring(i, end);
                boolean member = isMemberAccess(expression, i);
                if (BLOCKED_KEYWORDS.contains(identifier)) {
                    return "Keyword not allowed: " + identifier;
                }
                if (BLOCKED_MEMBERS.contains(identifier) || MUTATOR.matcher(identifier).matches()) {
                    return "Method or property not allowed: " + identifier;
                }
                boolean startsUpperCase = Character.isUpperCase(identifier.charAt(0));
                if (member) {
                    String getter = "get" + Character.toUpperCase(identifier.charAt(0)) + identifier.substring(1);
                    if (BLOCKED_MEMBERS.contains(getter)) {
                        return "Property not allowed: " + identifier;
                    }
                    if (packageLikeChain && startsUpperCase) {
                        return "Package qualified type reference not allowed: " + identifier;
                    }
                } else {
                    if (startsUpperCase && !types.contains(identifier) && !variables.contains(identifier)) {
                        return "Type not allowed: " + identifier;
                    }
                    packageLikeChain = !startsUpperCase && !variables.contains(identifier);
                }
                i = end;
            } else if (OPERATOR_CHARS.indexOf(c) >= 0) {
                int end = i + 1;
                while (end < length && OPERATOR_CHARS.indexOf(expression.charAt(end)) >= 0) {
                    end++;
                }
                String operator = expression.substring(i, end);
                if (operator.contains("//") || operator.contains("/*")) {
                    return "Comments are not allowed";
                }
                if (operator.contains("++") || operator.contains("--")) {
                    return "Increment and decrement operators are not allowed";
                }
                if (operator.indexOf('=') >= 0 && !COMPARISON_OPERATOR_RUN.matcher(operator).matches()) {
                    return "Assignment is not allowed: " + operator;
                }
                packageLikeChain = false;
                i = end;
            } else if (STRUCTURAL_CHARS.indexOf(c) >= 0) {
                if (c != '.' && c != '?') {
                    packageLikeChain = false;
                }
                i++;
            } else {
                return "Character not allowed: " + c;
            }
        }
        return null;
    }

    private static boolean isMemberAccess(String expression, int identifierStart) {
        int j = identifierStart - 1;
        while (j >= 0 && (Character.isWhitespace(expression.charAt(j)) || expression.charAt(j) == '?')) {
            j--;
        }
        return j >= 0 && expression.charAt(j) == '.';
    }

}
