package com.sunra.showroom.customer;

import com.sunra.showroom.auth.security.*;
import com.sunra.showroom.common.exception.GlobalExceptionHandler;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;

import org.springframework.security.test.context.support.WithMockUser;

import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;


@WebMvcTest(CustomerController.class)

@Import({
    SecurityConfig.class,
    JwtAuthenticationFilter.class,
    RestAuthenticationEntryPoint.class,
    RestAccessDeniedHandler.class,
    GlobalExceptionHandler.class
})

class CustomerControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    CustomerService service;

    @MockitoBean
    JwtTokenProvider jwtTokenProvider;


    // Valid customer registration data

    static final String VALID = """
        {
            "nic": "200012345678",
            "firstName": "Demo",
            "lastName": "Customer",
            "phone": "0770000123"
        }
        """;


    // Test 01 - Admin Can List Customers

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanList() throws Exception {

        when(service.list(false))
            .thenReturn(List.of());

        mvc.perform(
            get("/api/customers")
        )
        .andExpect(status().isOk());

        verify(service).list(false);

    }


    // Test 02 - Sales Can Search Customers

    @Test
    @WithMockUser(roles = "SALES")
    void salesCanSearch() throws Exception {

        when(service.search("Demo"))
            .thenReturn(List.of());

        mvc.perform(
            get("/api/customers/search")
                .param("keyword", "Demo")
        )
        .andExpect(status().isOk());

        verify(service).search("Demo");

    }


    // Test 03 - Stock User Cannot List Customers

    @Test
    @WithMockUser(roles = "STOCK")
    void stockCannotList() throws Exception {

        mvc.perform(
            get("/api/customers")
        )
        .andExpect(status().isForbidden());

        verifyNoInteractions(service);

    }


    // Test 04 - Unauthenticated User Denied

    @Test
    void anonymousDenied() throws Exception {

        mvc.perform(
            get("/api/customers")
        )
        .andExpect(status().isUnauthorized());

        verifyNoInteractions(service);

    }


    // Test 05 - Valid Customer Registration

    @Test
    @WithMockUser(roles = "SALES")
    void validRegistration() throws Exception {

        CustomerDto customer = new CustomerDto(

            1L,
            "200012345678",
            "Demo",
            "Customer",
            "0770000123",
            null,
            null,
            null,
            true,
            null,
            null

        );

        when(service.create(any()))
            .thenReturn(customer);

        mvc.perform(

            post("/api/customers")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID)

        )

        .andExpect(status().isCreated())

        .andExpect(
            jsonPath("$.customerId").value(1)
        );

        verify(service).create(any());

    }


    // Test 06 - Invalid NIC Rejected

    @Test
    @WithMockUser(roles = "ADMIN")
    void badNicRejected() throws Exception {

        mvc.perform(

            post("/api/customers")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    VALID.replace(
                        "200012345678",
                        "wrong"
                    )
                )

        )

        .andExpect(status().isBadRequest());

        verifyNoInteractions(service);

    }


    // Test 07 - Duplicate Customer Rejected

    @Test
    @WithMockUser(roles = "ADMIN")
    void duplicateRejected() throws Exception {

        when(service.create(any()))
            .thenThrow(
                new DuplicateKeyException("duplicate")
            );

        mvc.perform(

            post("/api/customers")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID)

        )

        .andExpect(status().isConflict());

    }


    // Test 08 - Customer Not Found

    @Test
    @WithMockUser(roles = "ADMIN")
    void missingCustomerReturns404() throws Exception {

        when(service.get(999L))
            .thenThrow(
                new CustomerNotFoundException(999L)
            );

        mvc.perform(
            get("/api/customers/999")
        )

        .andExpect(status().isNotFound());

    }


    // Test 09 - Purchase History and Deactivation

    @Test
    @WithMockUser(roles = "SALES")
    void historyAndDeactivate() throws Exception {

        when(service.history(1L))
            .thenReturn(List.of());

        mvc.perform(

            get("/api/customers/1/history")

        )

        .andExpect(status().isOk());


        CustomerDto inactiveCustomer = new CustomerDto(

            1L,
            "200012345678",
            "Demo",
            "Customer",
            "0770000123",
            null,
            null,
            null,
            false,
            null,
            null

        );

        when(service.deactivate(1L))
            .thenReturn(inactiveCustomer);


        mvc.perform(

            patch("/api/customers/1/deactivate")

        )

        .andExpect(status().isOk())

        .andExpect(
            jsonPath("$.isActive").value(false)
        );

        verify(service).deactivate(1L);

    }


    // Test 10 - Update Customer

    @Test
    @WithMockUser(roles = "SALES")
    void updateCustomer() throws Exception {

        mvc.perform(

            put("/api/customers/1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID)

        )

        .andExpect(status().isOk());

        verify(service).update(eq(1L), any());

    }


    // Test 11 - Reactivate Customer
    // New test added after PR review

    @Test
    @WithMockUser(roles = "SALES")
    void reactivateCustomer() throws Exception {

        CustomerDto activeCustomer = new CustomerDto(

            1L,
            "200012345678",
            "Demo",
            "Customer",
            "0770000123",
            null,
            null,
            null,
            true,
            null,
            null

        );

        when(service.activate(1L))
            .thenReturn(activeCustomer);

        mvc.perform(

            patch("/api/customers/1/activate")

        )

        .andExpect(status().isOk())

        .andExpect(
            jsonPath("$.customerId").value(1)
        )

        .andExpect(
            jsonPath("$.isActive").value(true)
        );

        verify(service).activate(1L);

    }


    // Test 12 - Invalid Customer ID
    // Must return 400 instead of 500

    @Test
    @WithMockUser(roles = "ADMIN")
    void invalidCustomerIdReturns400() throws Exception {

        mvc.perform(

            get("/api/customers/abc")

        )

        .andExpect(status().isBadRequest())

        .andExpect(
            jsonPath("$.status").value(400)
        );

        verifyNoInteractions(service);

    }

}