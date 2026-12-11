/*-
 * #%L
 * BroadleafCommerce Profile Web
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
package org.broadleafcommerce.profile.web.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.broadleafcommerce.profile.core.domain.ChallengeQuestion;
import org.broadleafcommerce.profile.core.domain.ChallengeQuestionImpl;
import org.broadleafcommerce.profile.core.domain.Customer;
import org.broadleafcommerce.profile.core.domain.CustomerImpl;
import org.broadleafcommerce.profile.core.service.ChallengeQuestionService;
import org.broadleafcommerce.profile.core.service.CustomerService;
import org.broadleafcommerce.profile.web.controller.validator.RegisterCustomerValidator;
import org.broadleafcommerce.profile.web.core.service.login.LoginService;
import org.easymock.Capture;
import org.easymock.EasyMock;
import org.junit.Before;
import org.junit.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

public class RegisterCustomerControllerBindingTest {

    private Capture<Customer> registeredCustomer;
    private ChallengeQuestion challengeQuestion;
    private MockMvc mockMvc;

    @Before
    public void setUp() {
        CustomerService customerService = EasyMock.niceMock(CustomerService.class);
        EasyMock.expect(customerService.createCustomerWithNullId()).andAnswer(CustomerImpl::new).anyTimes();
        registeredCustomer = EasyMock.newCapture();
        EasyMock.expect(customerService.registerCustomer(
                EasyMock.capture(registeredCustomer), EasyMock.eq("Passw0rd"), EasyMock.eq("Passw0rd")))
                .andAnswer(() -> (Customer) EasyMock.getCurrentArguments()[0])
                .anyTimes();

        RegisterCustomerController controller = new RegisterCustomerController();
        controller.customerService = customerService;
        controller.registerCustomerValidator = EasyMock.niceMock(RegisterCustomerValidator.class);
        controller.challengeQuestionService = EasyMock.niceMock(ChallengeQuestionService.class);
        challengeQuestion = new ChallengeQuestionImpl();
        challengeQuestion.setId(7L);
        EasyMock.expect(controller.challengeQuestionService.readChallengeQuestionById(7L))
                .andReturn(challengeQuestion).anyTimes();
        controller.loginService = EasyMock.niceMock(LoginService.class);
        EasyMock.replay(customerService, controller.registerCustomerValidator,
                controller.challengeQuestionService, controller.loginService);

        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    public void registrationDoesNotBindCustomerIdentityOrStateFields() throws Exception {
        mockMvc.perform(post("/registerCustomer/registerCustomer")
                .param("customer.id", "42")
                .param("customer.deactivated", "true")
                .param("customer.externalId", "victim-external-id")
                .param("customer.password", "precomputed-hash")
                .param("customer.username", "jane")
                .param("customer.emailAddress", "jane@example.com")
                .param("customer.firstName", "Jane")
                .param("customer.lastName", "Doe")
                .param("customer.challengeQuestion", "7")
                .param("customer.unencodedChallengeAnswer", "blue")
                .param("password", "Passw0rd")
                .param("passwordConfirm", "Passw0rd"));

        assertTrue(registeredCustomer.hasCaptured());
        Customer customer = registeredCustomer.getValue();
        assertNull(customer.getId());
        assertFalse(customer.isDeactivated());
        assertNull(customer.getExternalId());
        assertNull(customer.getPassword());
        assertEquals("jane", customer.getUsername());
        assertEquals("jane@example.com", customer.getEmailAddress());
        assertEquals("Jane", customer.getFirstName());
        assertEquals("Doe", customer.getLastName());
        assertSame(challengeQuestion, customer.getChallengeQuestion());
        assertEquals("blue", customer.getUnencodedChallengeAnswer());
    }

}
