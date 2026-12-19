package com.project.ecommerce.controller;

import com.project.ecommerce.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class PaymentControllerTest {

    private MockMvc mockMvc;

    @Mock
    private PaymentService paymentService;

    @InjectMocks
    private PaymentController paymentController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(paymentController).build();
    }

    @Test
    @DisplayName("POST /api/payment/create-order - Should return order id, key, and paise amount")
    void testCreateOrder_ReturnsKeyAndAmountInPaise() throws Exception {
        when(paymentService.createRazorpayOrder(anyDouble())).thenReturn("order_rzp_1");
        when(paymentService.getRazorpayKeyId()).thenReturn("rzp_test_123");

        String json = """
            {
                "amount": 199.5
            }
            """;

        mockMvc.perform(post("/api/payment/create-order")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("order_rzp_1"))
                .andExpect(jsonPath("$.key").value("rzp_test_123"))
                .andExpect(jsonPath("$.amountInPaise").value(19950));
    }

    @Test
    @DisplayName("POST /api/payment/create-order - Should reject non-positive amount")
    void testCreateOrder_RejectsInvalidAmount() throws Exception {
        String json = """
            {
                "amount": 0
            }
            """;

        mockMvc.perform(post("/api/payment/create-order")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Order amount must be greater than zero."));
    }
}
