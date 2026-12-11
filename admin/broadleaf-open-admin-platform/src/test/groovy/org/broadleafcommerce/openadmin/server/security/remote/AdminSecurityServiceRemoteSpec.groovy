/*-
 * #%L
 * BroadleafCommerce Open Admin Platform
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
package org.broadleafcommerce.openadmin.server.security.remote

import org.broadleafcommerce.common.exception.SecurityServiceException
import org.broadleafcommerce.openadmin.dto.Entity
import org.broadleafcommerce.openadmin.dto.PersistencePackage
import org.broadleafcommerce.openadmin.dto.SectionCrumb
import org.broadleafcommerce.openadmin.server.security.domain.AdminUser
import org.broadleafcommerce.openadmin.server.security.extension.AdminSecurityCheckExtensionManager
import org.broadleafcommerce.openadmin.server.security.service.AdminSecurityService
import org.broadleafcommerce.openadmin.server.security.service.RowLevelSecurityService
import org.broadleafcommerce.openadmin.server.security.service.type.PermissionType
import spock.lang.Specification
import spock.lang.Unroll

class AdminSecurityServiceRemoteSpec extends Specification {

    static final String AUTHORIZED_CEILING = 'org.broadleafcommerce.core.catalog.domain.Product'
    static final String TARGET_CEILING = 'org.broadleafcommerce.openadmin.server.security.domain.AdminUser'

    AdminUser adminUser = Mock(AdminUser)
    AdminSecurityService securityService = Mock(AdminSecurityService)
    RowLevelSecurityService rowLevelSecurityService = Mock(RowLevelSecurityService)
    AdminSecurityServiceRemote remote

    def setup() {
        AdminUser currentUser = adminUser
        remote = new AdminSecurityServiceRemote() {
            @Override
            AdminUser getPersistentAdminUser() {
                return currentUser
            }
        }
        remote.securityService = securityService
        remote.rowLevelSecurityService = rowLevelSecurityService
        remote.securityCheckExtensionManager = new AdminSecurityCheckExtensionManager()
    }

    PersistencePackage packageFor(String ceiling, String... crumbIdentifiers) {
        PersistencePackage pkg = new PersistencePackage()
        pkg.ceilingEntityFullyQualifiedClassname = ceiling
        pkg.entity = new Entity()
        pkg.sectionCrumbs = crumbIdentifiers.collect { new SectionCrumb(sectionIdentifier: it, sectionId: '1') } as SectionCrumb[]
        return pkg
    }

    @Unroll
    def "a section crumb naming an authorized entity does not authorize #operation on an unauthorized target"() {
        given:
        securityService.isUserQualifiedForOperationOnCeilingEntity(adminUser, _, AUTHORIZED_CEILING) >> true
        securityService.isUserQualifiedForOperationOnCeilingEntity(adminUser, _, TARGET_CEILING) >> false
        securityService.doesOperationExistForCeilingEntity(_, _) >> true
        rowLevelSecurityService._(*_) >> null

        when:
        remote.securityCheck(packageFor(TARGET_CEILING, AUTHORIZED_CEILING), operation)

        then:
        SecurityServiceException e = thrown()
        e.message.contains(TARGET_CEILING)

        where:
        operation << EntityOperationType.values()
    }

    def "the user must hold the permission on the target ceiling"() {
        given:
        securityService.isUserQualifiedForOperationOnCeilingEntity(adminUser, PermissionType.READ, TARGET_CEILING) >> true

        when:
        remote.securityCheck(packageFor(TARGET_CEILING, AUTHORIZED_CEILING), EntityOperationType.FETCH)

        then:
        noExceptionThrown()
    }

    def "an explicit security ceiling is authorized instead of the ceiling entity or crumbs"() {
        given:
        PersistencePackage pkg = packageFor(TARGET_CEILING, AUTHORIZED_CEILING)
        pkg.securityCeilingEntityFullyQualifiedClassname = 'org.example.SecurityCeiling'

        when:
        remote.securityCheck(pkg, EntityOperationType.FETCH)

        then:
        1 * securityService.isUserQualifiedForOperationOnCeilingEntity(adminUser, PermissionType.READ, 'org.example.SecurityCeiling') >> true
        0 * securityService.isUserQualifiedForOperationOnCeilingEntity(_, _, _)
    }

    def "multiple ceilings require the permission on every ceiling"() {
        given:
        securityService.isUserQualifiedForOperationOnCeilingEntity(adminUser, PermissionType.UPDATE, AUTHORIZED_CEILING) >> true
        securityService.isUserQualifiedForOperationOnCeilingEntity(adminUser, PermissionType.UPDATE, TARGET_CEILING) >> false
        securityService.doesOperationExistForCeilingEntity(_, _) >> true

        when:
        remote.securityCheck([AUTHORIZED_CEILING, TARGET_CEILING] as String[], EntityOperationType.UPDATE)

        then:
        SecurityServiceException e = thrown()
        e.message.contains(TARGET_CEILING)
    }
}
