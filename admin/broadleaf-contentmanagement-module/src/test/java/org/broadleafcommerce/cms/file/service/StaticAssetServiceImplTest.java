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
package org.broadleafcommerce.cms.file.service;

import org.broadleafcommerce.cms.file.StaticAssetMultiTenantExtensionManager;
import org.broadleafcommerce.cms.file.dao.StaticAssetDao;
import org.broadleafcommerce.cms.file.domain.StaticAsset;
import org.broadleafcommerce.common.file.service.StaticAssetPathServiceImpl;
import org.broadleafcommerce.openadmin.server.service.artifact.image.ImageArtifactProcessor;
import org.easymock.EasyMock;
import org.junit.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static junit.framework.TestCase.assertTrue;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/**
 * Created by bpolster.
 */
public class StaticAssetServiceImplTest {

    @Test
    public void testConvertURLProperties() throws Exception {
        StaticAssetPathServiceImpl staticAssetPathService = new StaticAssetPathServiceImpl();
        staticAssetPathService.setStaticAssetUrlPrefix("cmsstatic");
        staticAssetPathService.setStaticAssetEnvironmentUrlPrefix("http://images.mysite.com/myapp/cmsstatic");

        String url = staticAssetPathService.convertAssetPath("/cmsstatic/product.jpg", "myapp", false);
        assertTrue(url.equals("http://images.mysite.com/myapp/cmsstatic/product.jpg"));

        staticAssetPathService.setStaticAssetEnvironmentUrlPrefix("http://images.mysite.com");
        url = staticAssetPathService.convertAssetPath("/cmsstatic/product.jpg", "myapp", false);
        assertTrue(url.equals("http://images.mysite.com/product.jpg"));

        url = staticAssetPathService.convertAssetPath("/cmsstatic/product.jpg", "myapp", true);
        assertTrue(url.equals("https://images.mysite.com/product.jpg"));


        staticAssetPathService.setStaticAssetEnvironmentUrlPrefix(null);
        url = staticAssetPathService.convertAssetPath("/cmsstatic/product.jpg", "myapp", true);
        assertTrue(url.equals("/myapp/cmsstatic/product.jpg"));

        url = staticAssetPathService.convertAssetPath("cmsstatic/product.jpg", "myapp", true);
        assertTrue(url.equals("/myapp/cmsstatic/product.jpg"));

    }

    @Test
    public void testWhenEmptyFileExtensions() throws IOException {
        StaticAssetServiceImpl assetService = new StaticAssetServiceImpl();
        MockMultipartFile file = new MockMultipartFile("text.txt", this.getClass().getResourceAsStream("/testfile/text-file.txt"));
        assetService.validateFileExtension(file);
    }

    @Test(expected = IOException.class)
    public void testThrowDisabledFileExtensions() throws IOException {
        StaticAssetServiceImpl assetService = new StaticAssetServiceImpl();
        assetService.setDisabledFileExtensions("txt");
        MockMultipartFile file = new MockMultipartFile("text.txt", this.getClass().getResourceAsStream("/testfile/text-file.txt"));
        assetService.validateFileExtension(file);
    }

    @Test
    public void testOkWhenMultipleDisableFileExtensions() throws IOException {
        StaticAssetServiceImpl assetService = new StaticAssetServiceImpl();
        assetService.setDisabledFileExtensions("pdf,png");
        MockMultipartFile file = new MockMultipartFile("text.txt", this.getClass().getResourceAsStream("/testfile/text-file.txt"));
        assetService.validateFileExtension(file);
    }

    @Test
    public void testWhitelistFirstDisableFileExtensions() throws IOException {
        StaticAssetServiceImpl assetService = new StaticAssetServiceImpl();
        assetService.setDisabledFileExtensions("pdf,png");
        assetService.setAllowedFileExtensions("txt,png");
        InputStream resourceAsStream = this.getClass().getResourceAsStream("/testfile/text-file.txt");
        MockMultipartFile file = new MockMultipartFile("text.txt", resourceAsStream);
        assetService.validateFileExtension(file);
        file = new MockMultipartFile("img.png", this.getClass().getResourceAsStream("/testfile/img.png"));
        assetService.validateFileExtension(file);
    }

    @Test(expected = IOException.class)
    public void testWhitelistFileExtensions() throws IOException {
        StaticAssetServiceImpl assetService = new StaticAssetServiceImpl();
        assetService.setAllowedFileExtensions("txt");
        MockMultipartFile file = new MockMultipartFile("text.txt", this.getClass().getResourceAsStream("/testfile/text-file.txt"));
        assetService.validateFileExtension(file);
        file = new MockMultipartFile("img.png", this.getClass().getResourceAsStream("/testfile/img.png"));
        assetService.validateFileExtension(file);
    }

    @Test
    public void testUploadedFileNamePathSegmentsAreStripped() {
        StaticAssetServiceImpl assetService = createUploadAssetService();
        Map<String, String> properties = new HashMap<>();
        properties.put("entityType", "product");
        properties.put("entityId", "1");

        StaticAsset asset = assetService.createStaticAssetFromFile(
                textFile("../../../../webapps/ROOT/shell.jsp"), properties);
        assertEquals("/product/1/shell.jsp", asset.getFullUrl());
        assertEquals("shell.jsp", asset.getName());

        asset = assetService.createStaticAssetFromFile(textFile("..\\..\\..\\webapps\\ROOT\\shell.jsp"), null);
        assertEquals("/shell.jsp", asset.getFullUrl());
    }

    @Test
    public void testUploadedFileNameWithoutBaseNameIsRejected() {
        StaticAssetServiceImpl assetService = createUploadAssetService();
        assertThrows(IllegalArgumentException.class,
                () -> assetService.createStaticAssetFromFile(textFile("../.."), null));
    }

    @Test
    public void testAssetUrlWithTraversalSegmentIsRejected() {
        StaticAssetServiceImpl assetService = createUploadAssetService();
        Map<String, String> properties = new HashMap<>();
        properties.put("entityType", "product");
        properties.put("entityId", "..");

        assertThrows(IllegalArgumentException.class, () -> assetService.createStaticAsset(
                new ByteArrayInputStream(new byte[]{'a'}), "shell.jsp", 1, properties));
    }

    private MockMultipartFile textFile(String originalFilename) {
        return new MockMultipartFile("file", originalFilename, "text/plain",
                "<% out.println(1); %>".getBytes(StandardCharsets.UTF_8));
    }

    private StaticAssetServiceImpl createUploadAssetService() {
        StaticAssetDao staticAssetDao = EasyMock.createNiceMock(StaticAssetDao.class);
        EasyMock.expect(staticAssetDao.addOrUpdateStaticAsset(EasyMock.anyObject(StaticAsset.class), EasyMock.anyBoolean()))
                .andAnswer(() -> (StaticAsset) EasyMock.getCurrentArguments()[0]).anyTimes();
        StaticAssetStorageService storageService = EasyMock.createNiceMock(StaticAssetStorageService.class);
        ImageArtifactProcessor imageArtifactProcessor = EasyMock.createNiceMock(ImageArtifactProcessor.class);
        EasyMock.replay(staticAssetDao, storageService, imageArtifactProcessor);

        StaticAssetServiceImpl assetService = new StaticAssetServiceImpl();
        assetService.staticAssetDao = staticAssetDao;
        assetService.staticAssetStorageService = storageService;
        assetService.imageArtifactProcessor = imageArtifactProcessor;
        assetService.staticAssetExtensionManager = new StaticAssetMultiTenantExtensionManager();
        assetService.shouldAcceptNonImageAsset = true;
        assetService.storeAssetsOnFileSystem = true;
        return assetService;
    }

}
