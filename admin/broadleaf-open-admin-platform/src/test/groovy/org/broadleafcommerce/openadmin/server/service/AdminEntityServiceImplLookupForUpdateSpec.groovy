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
package org.broadleafcommerce.openadmin.server.service

import org.broadleafcommerce.openadmin.dto.Entity
import org.broadleafcommerce.openadmin.dto.PersistencePackage
import org.broadleafcommerce.openadmin.dto.SectionCrumb
import org.broadleafcommerce.openadmin.server.domain.PersistencePackageRequest
import org.broadleafcommerce.openadmin.server.factory.PersistencePackageFactory
import org.broadleafcommerce.openadmin.server.service.persistence.PersistenceResponse
import spock.lang.Specification

class AdminEntityServiceImplLookupForUpdateSpec extends Specification {

    static final String TARGET_CEILING = 'org.broadleafcommerce.openadmin.server.security.domain.AdminUser'
    static final String CRUMB_CEILING = 'org.broadleafcommerce.core.catalog.domain.Product'

    def "a lookup-for-update add does not take its security ceiling from a section crumb"() {
        given:
        PersistencePackage pkg = new PersistencePackage()
        pkg.ceilingEntityFullyQualifiedClassname = TARGET_CEILING
        pkg.entity = new Entity()
        pkg.sectionCrumbs = [new SectionCrumb(sectionIdentifier: CRUMB_CEILING, sectionId: '1')] as SectionCrumb[]

        PersistencePackageFactory factory = Mock(PersistencePackageFactory) {
            create(_) >> pkg
        }
        DynamicEntityService dynamicEntityService = Mock(DynamicEntityService)
        AdminEntityServiceImpl adminEntityService = new AdminEntityServiceImpl()
        adminEntityService.persistencePackageFactory = factory
        adminEntityService.service = dynamicEntityService

        PersistencePackageRequest request = new PersistencePackageRequest()
        request.updateLookupType = true

        when:
        adminEntityService.add(request)

        then:
        1 * dynamicEntityService.update({ PersistencePackage p ->
            p.securityCeilingEntityFullyQualifiedClassname == TARGET_CEILING
        }) >> new PersistenceResponse()
    }
}
