/*-
 * #%L
 * BroadleafCommerce Framework Web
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
package org.broadleafcommerce.core.web.controller.account;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.broadleafcommerce.common.exception.ServiceException;
import org.broadleafcommerce.core.pricing.service.exception.PricingException;
import org.broadleafcommerce.profile.core.domain.Customer;
import org.broadleafcommerce.profile.core.domain.CustomerImpl;
import org.broadleafcommerce.profile.core.service.CustomerService;
import org.broadleafcommerce.profile.web.controller.validator.RegisterCustomerValidator;
import org.broadleafcommerce.profile.web.core.form.RegisterCustomerForm;
import org.broadleafcommerce.profile.web.core.service.login.LoginService;
import org.broadleafcommerce.profile.web.core.service.register.RegistrationService;
import org.easymock.Capture;
import org.easymock.EasyMock;
import org.junit.Before;
import org.junit.Test;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class BroadleafRegisterControllerBindingTest {

    private Capture<Customer> registeredCustomer;
    private MockMvc mockMvc;

    @Before
    public void setUp() {
        RegistrationService registrationService = EasyMock.niceMock(RegistrationService.class);
        EasyMock.expect(registrationService.initCustomerRegistrationForm()).andAnswer(() -> {
            RegisterCustomerForm form = new RegisterCustomerForm();
            form.setCustomer(new CustomerImpl());
            return form;
        }).anyTimes();

        CustomerService customerService = EasyMock.niceMock(CustomerService.class);
        registeredCustomer = EasyMock.newCapture();
        EasyMock.expect(customerService.registerCustomer(
                EasyMock.capture(registeredCustomer), EasyMock.eq("Passw0rd"), EasyMock.eq("Passw0rd")))
                .andAnswer(() -> (Customer) EasyMock.getCurrentArguments()[0])
                .anyTimes();

        SiteRegisterController controller = new SiteRegisterController();
        controller.setUseEmailForLogin(true);
        controller.registrationService = registrationService;
        controller.customerService = customerService;
        controller.registerCustomerValidator = EasyMock.niceMock(RegisterCustomerValidator.class);
        controller.loginService = EasyMock.niceMock(LoginService.class);
        EasyMock.replay(registrationService, customerService, controller.registerCustomerValidator,
                controller.loginService);

        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    public void registrationDoesNotBindCustomerIdentityOrStateFields() throws Exception {
        assertHostileFieldsNotBound("/register");
    }

    @Test
    public void registrationWithRenamedFormDoesNotBindCustomerIdentityOrStateFields() throws Exception {
        assertHostileFieldsNotBound("/register/renamed");
    }

    private void assertHostileFieldsNotBound(String path) throws Exception {
        mockMvc.perform(post(path)
                .param("customer.id", "42")
                .param("customer.deactivated", "true")
                .param("customer.externalId", "victim-external-id")
                .param("customer.password", "precomputed-hash")
                .param("customer.emailAddress", "jane@example.com")
                .param("customer.firstName", "Jane")
                .param("customer.lastName", "Doe")
                .param("password", "Passw0rd")
                .param("passwordConfirm", "Passw0rd"));

        assertTrue(registeredCustomer.hasCaptured());
        Customer customer = registeredCustomer.getValue();
        assertNull(customer.getId());
        assertFalse(customer.isDeactivated());
        assertNull(customer.getExternalId());
        assertNull(customer.getPassword());
        assertEquals("jane@example.com", customer.getUsername());
        assertEquals("jane@example.com", customer.getEmailAddress());
        assertEquals("Jane", customer.getFirstName());
        assertEquals("Doe", customer.getLastName());
    }

    /**
     * Mirrors how a site exposes {@link BroadleafRegisterController}: a subclass that adds the request mappings.
     */
    @Controller
    @RequestMapping("/register")
    public static class SiteRegisterController extends BroadleafRegisterController {

        @PostMapping
        @Override
        public String processRegister(
                @ModelAttribute("registerCustomerForm") RegisterCustomerForm registerCustomerForm,
                BindingResult errors,
                HttpServletRequest request,
                HttpServletResponse response,
                Model model
        ) throws ServiceException, PricingException {
            return super.processRegister(registerCustomerForm, errors, request, response, model);
        }

        @ModelAttribute("registerCustomerForm")
        @Override
        public RegisterCustomerForm initCustomerRegistrationForm() {
            return super.initCustomerRegistrationForm();
        }

        @PostMapping("/renamed")
        public String processRenamedRegister(
                @ModelAttribute("signupForm") RegisterCustomerForm signupForm,
                BindingResult errors,
                HttpServletRequest request,
                HttpServletResponse response,
                Model model
        ) throws ServiceException, PricingException {
            return super.processRegister(signupForm, errors, request, response, model);
        }

        @ModelAttribute("signupForm")
        public RegisterCustomerForm initSignupForm() {
            return super.initCustomerRegistrationForm();
        }

    }

}
