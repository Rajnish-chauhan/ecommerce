package com.project.ecommerce.controller;

import com.project.ecommerce.dto.OrderDTO;
import com.project.ecommerce.dto.OrderItemDTO;
import com.project.ecommerce.service.OrderService;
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

import java.util.Date;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class OrderControllerTest {

    private MockMvc mockMvc;

    @Mock
    private OrderService orderService;

    @InjectMocks
    private OrderController orderController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(orderController).build();
    }

    @Test
    @DisplayName("GET /orders/all-orders - Should forward X-User-Id header to admin check")
    void testGetAllOrdersForAdmin() throws Exception {
        OrderDTO dto = new OrderDTO("ord_1", 1999.0, "Confirmed", new Date(), "Buyer", "buyer@example.com",
                List.of(new OrderItemDTO("Keyboard", 1999.0, 1)));
        when(orderService.getAllOrdersForAdmin("admin_1")).thenReturn(List.of(dto));

        mockMvc.perform(get("/orders/all-orders").header("X-User-Id", "admin_1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("ord_1"))
                .andExpect(jsonPath("$[0].status").value("Confirmed"));
    }

    @Test
    @DisplayName("PUT /orders/{orderId}/status - Should update order status for admin")
    void testUpdateOrderStatus() throws Exception {
        OrderDTO updated = new OrderDTO("ord_1", 1999.0, "Delivered", new Date(), "Buyer", "buyer@example.com", List.of());
        when(orderService.updateOrderStatus("ord_1", "Delivered", "admin_1")).thenReturn(updated);

        mockMvc.perform(put("/orders/{orderId}/status", "ord_1")
                        .header("X-User-Id", "admin_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"Delivered\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("Delivered"));
    }

    @Test
    @DisplayName("POST /orders/admin/create - Should create admin order")
    void testCreateAdminOrder() throws Exception {
        OrderDTO created = new OrderDTO("ord_2", 2499.0, "Confirmed", new Date(), "Buyer", "buyer@example.com", List.of());
        when(orderService.createOrderForAdmin(eq("admin_1"), eq("buyer@example.com"), anyMap(), eq("Confirmed")))
                .thenReturn(created);

        String payload = """
            {
                "customerEmail": "buyer@example.com",
                "status": "Confirmed",
                "productQuantities": { "prod_1": 1 }
            }
            """;

        mockMvc.perform(post("/orders/admin/create")
                        .header("X-User-Id", "admin_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("ord_2"))
                .andExpect(jsonPath("$.totalAmount").value(2499.0));
    }

    @Test
    @DisplayName("POST /orders/place-cod/{userId} - Should place COD order")
    void testPlaceCodOrder() throws Exception {
        OrderDTO dto = new OrderDTO("ord_cod", 999.0, "Confirmed", new Date(), "Buyer", "buyer@example.com", List.of());
        dto.setPaymentMethod("COD");
        when(orderService.placeCodOrder(eq("user_1"), anyMap(), eq(999.0), eq("123 Main St"), eq("9876543210")))
                .thenReturn(dto);

        String payload = """
            {
                "productQuantities": { "prod_1": 1 },
                "totalAmount": 999.0,
                "shippingAddress": "123 Main St",
                "contactPhone": "9876543210"
            }
            """;

        mockMvc.perform(post("/orders/place-cod/{userId}", "user_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("ord_cod"))
                .andExpect(jsonPath("$.paymentMethod").value("COD"));
    }

    @Test
    @DisplayName("PUT /orders/{orderId}/cancel - Should cancel user order")
    void testCancelUserOrder() throws Exception {
        OrderDTO cancelled = new OrderDTO("ord_1", 999.0, "Cancelled", new Date(), "Buyer", "buyer@example.com", List.of());
        when(orderService.cancelOrderByUser("ord_1", "user_1")).thenReturn(cancelled);

        mockMvc.perform(put("/orders/{orderId}/cancel", "ord_1")
                        .header("X-User-Id", "user_1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("Cancelled"));
    }
}
