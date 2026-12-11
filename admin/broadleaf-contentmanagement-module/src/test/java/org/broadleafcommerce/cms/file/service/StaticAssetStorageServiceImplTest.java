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

import org.apache.commons.io.FileUtils;
import org.broadleafcommerce.cms.field.type.StorageType;
import org.broadleafcommerce.cms.file.domain.StaticAsset;
import org.broadleafcommerce.cms.file.domain.StaticAssetImpl;
import org.broadleafcommerce.common.file.domain.FileWorkArea;
import org.broadleafcommerce.common.file.service.BroadleafFileService;
import org.easymock.EasyMock;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.env.MockEnvironment;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class StaticAssetStorageServiceImplTest {

    private File root;
    private File workAreaDir;
    private BroadleafFileService fileService;
    private StaticAssetStorageServiceImpl storageService;

    @Before
    public void setUp() throws IOException {
        root = Files.createTempDirectory("blc-asset-storage-test").toFile();
        workAreaDir = new File(root, "work" + File.separator + "area");
        assertTrue(workAreaDir.mkdirs());

        FileWorkArea workArea = new FileWorkArea();
        workArea.setFilePathLocation(workAreaDir.getAbsolutePath() + File.separator);
        fileService = EasyMock.createNiceMock(BroadleafFileService.class);
        EasyMock.expect(fileService.initializeWorkArea()).andReturn(workArea).anyTimes();
        EasyMock.replay(fileService);

        storageService = new StaticAssetStorageServiceImpl();
        storageService.broadleafFileService = fileService;
        storageService.env = new MockEnvironment();
    }

    @After
    public void tearDown() throws IOException {
        FileUtils.deleteDirectory(root);
    }

    @Test
    public void testFileSystemAssetIsWrittenInsideWorkArea() throws IOException {
        storageService.createStaticAssetStorage(content(), fileSystemAsset("/product/1/ok.txt"));

        assertTrue(new File(workAreaDir, "product" + File.separator + "1" + File.separator + "ok.txt").exists());
    }

    @Test
    public void testFileSystemAssetPathOutsideWorkAreaIsNotWritten() {
        StaticAsset asset = fileSystemAsset("/product/1/../../../../escaped/shell.jsp");

        assertThrows(IOException.class, () -> storageService.createStaticAssetStorage(content(), asset));
        assertFalse(new File(root, "escaped" + File.separator + "shell.jsp").exists());
        assertFalse(new File(root, "escaped").exists());
    }

    private StaticAsset fileSystemAsset(String fullUrl) {
        StaticAsset asset = new StaticAssetImpl();
        asset.setStorageType(StorageType.FILESYSTEM);
        asset.setFullUrl(fullUrl);
        asset.setFileSize(3L);
        return asset;
    }

    private ByteArrayInputStream content() {
        return new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8));
    }

}
