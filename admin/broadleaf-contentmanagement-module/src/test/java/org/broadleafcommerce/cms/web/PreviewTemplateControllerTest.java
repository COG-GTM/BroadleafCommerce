/*-
 * #%L
 * BroadleafCommerce CMS Module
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
package org.broadleafcommerce.cms.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

public class PreviewTemplateControllerTest {

    private static String preview(PreviewTemplateController controller, String contextPath, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", contextPath + path);
        request.setContextPath(contextPath);
        return controller.displayPreview(request);
    }

    private static void assertNotFound(PreviewTemplateController controller, String path) {
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> preview(controller, "", path));
        assertEquals(HttpStatus.NOT_FOUND, e.getStatusCode());
    }

    private static PreviewTemplateController controllerAllowing(String allowed) {
        PreviewTemplateController controller = new PreviewTemplateController();
        controller.setAllowedTemplatePaths(allowed);
        return controller;
    }

    @Test
    public void testThymeleafFragmentExpressionIsRejected() {
        PreviewTemplateController controller = controllerAllowing("content/page");
        assertNotFound(controller, "/preview/x::__${T(java.lang.Runtime).getRuntime().exec('id')}__");
        assertNotFound(controller, "/preview/content/page::__${7*7}__");
        assertNotFound(controller, "/preview/content/page::main");
        assertNotFound(controller, "/preview/~{content/page}");
    }

    @Test
    public void testPathTraversalIsRejected() {
        PreviewTemplateController controller = controllerAllowing("content/page");
        assertNotFound(controller, "/preview/../admin/secret");
        assertNotFound(controller, "/preview/content/../../WEB-INF/views/login");
        assertNotFound(controller, "/preview/content/./page");
    }

    @Test
    public void testUnlistedTemplateIsRejected() {
        assertNotFound(controllerAllowing("content/page"), "/preview/content/other");
        assertNotFound(new PreviewTemplateController(), "/preview/content/page");
    }

    @Test
    public void testAllowListedTemplateIsMappedUnderTemplatesRoot() {
        PreviewTemplateController controller = controllerAllowing(" content/page , /layout/home ");
        assertEquals("templates/content/page", preview(controller, "", "/preview/content/page"));
        assertEquals("templates/layout/home", preview(controller, "/shop", "/preview/layout/home"));
    }

    @Test
    public void testUnsafeAllowListEntryIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> controllerAllowing("content/page::__${7*7}__"));
        assertThrows(IllegalArgumentException.class, () -> controllerAllowing("../admin/secret"));
        // "__" is Thymeleaf's preprocessing marker and is rewritten to "." by JSCompatibilityRequestWrapper
        assertThrows(IllegalArgumentException.class, () -> controllerAllowing("content/my__page"));
    }
}
