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

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Renders preview templates for requests under {@code /preview/}. Only templates listed in the
 * {@code preview.template.allowed.paths} property can be previewed; the request path is used solely as a
 * lookup key and is never passed to the view resolver.
 */
@Controller
@RequestMapping(PreviewTemplateController.REQUEST_MAPPING_PREFIX + "**")
public class PreviewTemplateController {
    public static final String REQUEST_MAPPING_PREFIX = "/preview/";
    private static final String TEMPLATE_PATH_PREFIX = "templates/";
    private static final Pattern SAFE_TEMPLATE_PATH = Pattern.compile("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*(\\.[A-Za-z0-9]+)?");

    protected Map<String, String> previewViewNames = Collections.emptyMap();

    @Value("${preview.template.allowed.paths:}")
    public void setAllowedTemplatePaths(String allowedTemplatePaths) {
        Map<String, String> viewNames = new HashMap<>();
        for (String entry : allowedTemplatePaths.split(",")) {
            String templatePath = entry.trim().replaceFirst("^/+", "");
            if (templatePath.isEmpty()) {
                continue;
            }
            if (!SAFE_TEMPLATE_PATH.matcher(templatePath).matches() || templatePath.contains("__")) {
                throw new IllegalArgumentException("Invalid preview template path: " + entry.trim());
            }
            viewNames.put(templatePath, TEMPLATE_PATH_PREFIX + templatePath);
        }
        previewViewNames = Collections.unmodifiableMap(viewNames);
    }

    @RequestMapping
    public String displayPreview(HttpServletRequest httpServletRequest) {
        String requestURIPrefix = httpServletRequest.getContextPath() + REQUEST_MAPPING_PREFIX;
        String requestURI = httpServletRequest.getRequestURI();
        String viewName = null;
        if (requestURI != null && requestURI.startsWith(requestURIPrefix)) {
            viewName = previewViewNames.get(requestURI.substring(requestURIPrefix.length()));
        }
        if (viewName == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return viewName;
    }

}
