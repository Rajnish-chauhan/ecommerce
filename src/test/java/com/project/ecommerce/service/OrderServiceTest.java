package com.project.ecommerce.service;

import com.project.ecommerce.dto.OrderDTO;
import com.project.ecommerce.model.OrderItem;
import com.project.ecommerce.model.Orders;
import com.project.ecommerce.model.Product;
import com.project.ecommerce.model.User;
import com.project.ecommerce.repo.OrderRepository;
import com.project.ecommerce.repo.ProductRepository;
import com.project.ecommerce.repo.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private EmailService emailService;

    @Mock
    private OrderRepository orderRepository;

    @InjectMocks
    private OrderService orderService;

    private User user;
    private Product product;
    private static final String TEST_SECRET = "test_razorpay_secret";

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(orderService, "razorpaySecret", TEST_SECRET);

        user = new User();
        user.setId("user_1");
        user.setName("Buyer");
        user.setEmail("buyer@example.com");

        product = new Product();
        product.setId("prod_1");
        product.setName("Laptop");
        product.setPrice(1000.0);
        product.setStock(10);
    }

    private String sign(String orderId, String paymentId) throws Exception {
        Mac sha256Hmac = Mac.getInstance("HmacSHA256");
        sha256Hmac.init(new SecretKeySpec(TEST_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] hash = sha256Hmac.doFinal((orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : hash) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    @Test
    @DisplayName("Should verify Razorpay signature, deduct stock, and place order")
    void testPlaceOrder_Success() throws Exception {
        String rzpOrderId = "order_123";
        String rzpPayId = "pay_456";
        String signature = sign(rzpOrderId, rzpPayId);

        when(orderRepository.existsByRazorpayOrderId(rzpOrderId)).thenReturn(false);
        when(userRepository.findById("user_1")).thenReturn(Optional.of(user));
        when(productRepository.findById("prod_1")).thenReturn(Optional.of(product));
        when(orderRepository.save(any(Orders.class))).thenAnswer(inv -> {
            Orders o = inv.getArgument(0);
            o.setId("ord_999");
            return o;
        });

        OrderDTO dto = orderService.placeOrder("user_1", Map.of("prod_1", 2), 2000.0, rzpPayId, rzpOrderId, signature);

        assertEquals("ord_999", dto.getId());
        assertEquals(2000.0, dto.getTotalAmount());
        assertEquals(8, product.getStock());
        verify(productRepository).save(product);
        verify(orderRepository).save(any(Orders.class));
    }

    @Test
    @DisplayName("Should reject non-positive item quantities")
    void testPlaceOrder_RejectsNonPositiveQuantity() throws Exception {
        String rzpOrderId = "order_124";
        String rzpPayId = "pay_457";
        String signature = sign(rzpOrderId, rzpPayId);

        when(orderRepository.existsByRazorpayOrderId(rzpOrderId)).thenReturn(false);
        when(userRepository.findById("user_1")).thenReturn(Optional.of(user));

        assertThrows(IllegalArgumentException.class, () ->
                orderService.placeOrder("user_1", Map.of("prod_1", -3), 0.0, rzpPayId, rzpOrderId, signature));
    }

    @Test
    @DisplayName("Should handle removed product reference safely when reading orders")
    void testGetOrderByUser_NullProductFallback() {
        OrderItem deletedProductItem = new OrderItem();
        deletedProductItem.setProduct(null);
        deletedProductItem.setQuantity(1);

        Orders order = new Orders();
        order.setId("ord_old");
        order.setUser(user);
        order.setTotalAmount(500.0);
        order.setStatus("Confirmed");
        order.setOrderDate(new Date());
        order.setOrderItems(List.of(deletedProductItem));

        when(userRepository.findById("user_1")).thenReturn(Optional.of(user));
        when(orderRepository.findByUser(user)).thenReturn(List.of(order));

        List<OrderDTO> result = orderService.getOrderByUser("user_1");

        assertEquals(1, result.size());
        assertEquals("Removed Product", result.get(0).getOrderItems().get(0).getProductName());
    }

    @Test
    @DisplayName("Should allow admin to create order by customer email and deduct stock")
    void testCreateOrderForAdmin_Success() {
        User admin = new User();
        admin.setId("admin_1");
        admin.setRole("ADMIN");

        when(userRepository.findById("admin_1")).thenReturn(Optional.of(admin));
        when(userRepository.findByEmail("buyer@example.com")).thenReturn(user);
        when(productRepository.findById("prod_1")).thenReturn(Optional.of(product));
        when(orderRepository.save(any(Orders.class))).thenAnswer(inv -> {
            Orders o = inv.getArgument(0);
            o.setId("ord_admin_1");
            return o;
        });

        OrderDTO created = orderService.createOrderForAdmin("admin_1", "Buyer@example.com", Map.of("prod_1", 3), "processing");

        assertEquals("ord_admin_1", created.getId());
        assertEquals("Processing", created.getStatus());
        assertEquals(3000.0, created.getTotalAmount());
        assertEquals(7, product.getStock());
    }

    @Test
    @DisplayName("Should allow admin to update order status and reject invalid statuses")
    void testUpdateOrderStatus() {
        User admin = new User();
        admin.setId("admin_1");
        admin.setRole("ADMIN");

        Orders existing = new Orders();
        existing.setId("ord_1");
        existing.setUser(user);
        existing.setStatus("Confirmed");
        existing.setTotalAmount(1000.0);
        existing.setOrderDate(new Date());

        when(userRepository.findById("admin_1")).thenReturn(Optional.of(admin));
        when(orderRepository.findById("ord_1")).thenReturn(Optional.of(existing));
        when(orderRepository.save(any(Orders.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderDTO updated = orderService.updateOrderStatus("ord_1", "shipped", "admin_1");
        assertEquals("Shipped", updated.getStatus());

        assertThrows(IllegalArgumentException.class, () ->
                orderService.updateOrderStatus("ord_1", "unknown_status", "admin_1"));
    }

    @Test
    @DisplayName("Should NOT mutate first product stock if second product fails validation")
    void testPlaceOrder_DoesNotCorruptStockOnPartialFailure() throws Exception {
        Product secondLowStock = new Product();
        secondLowStock.setId("prod_2");
        secondLowStock.setName("Mouse");
        secondLowStock.setPrice(500.0);
        secondLowStock.setStock(1);

        String rzpOrderId = "order_atomic_1";
        String rzpPayId = "pay_atomic_1";
        String signature = sign(rzpOrderId, rzpPayId);

        Map<String, Integer> items = new LinkedHashMap<>();
        items.put("prod_1", 2);
        items.put("prod_2", 5); // Exceeds stock of 1

        when(orderRepository.existsByRazorpayOrderId(rzpOrderId)).thenReturn(false);
        when(userRepository.findById("user_1")).thenReturn(Optional.of(user));
        when(productRepository.findById("prod_1")).thenReturn(Optional.of(product));
        when(productRepository.findById("prod_2")).thenReturn(Optional.of(secondLowStock));

        assertThrows(IllegalArgumentException.class, () ->
                orderService.placeOrder("user_1", items, 4500.0, rzpPayId, rzpOrderId, signature));

        assertEquals(10, product.getStock(), "First product stock must remain untouched when validation fails.");
        verify(productRepository, never()).save(any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should place Cash on Delivery order with shipping snapshot and deduct stock")
    void testPlaceCodOrder_Success() {
        when(userRepository.findById("user_1")).thenReturn(Optional.of(user));
        when(productRepository.findById("prod_1")).thenReturn(Optional.of(product));
        when(orderRepository.save(any(Orders.class))).thenAnswer(inv -> {
            Orders o = inv.getArgument(0);
            o.setId("ord_cod_1");
            return o;
        });

        OrderDTO dto = orderService.placeCodOrder("user_1", Map.of("prod_1", 2), 2000.0,
                "221B Baker Street, Delhi", "9876543210");

        assertEquals("ord_cod_1", dto.getId());
        assertEquals("COD", dto.getPaymentMethod());
        assertEquals("221B Baker Street, Delhi", dto.getShippingAddress());
        assertEquals("9876543210", dto.getContactPhone());
        assertEquals(8, product.getStock());
    }

    @Test
    @DisplayName("Should allow owner to cancel Confirmed order and restore product stock")
    void testCancelOrderByUser_RestoresStock() {
        OrderItem item = new OrderItem();
        item.setProduct(product);
        item.setQuantity(3);

        Orders existing = new Orders();
        existing.setId("ord_cancel_1");
        existing.setUser(user);
        existing.setStatus("Confirmed");
        existing.setTotalAmount(3000.0);
        existing.setOrderDate(new Date());
        existing.setOrderItems(List.of(item));

        when(orderRepository.findById("ord_cancel_1")).thenReturn(Optional.of(existing));
        when(productRepository.findById("prod_1")).thenReturn(Optional.of(product));
        when(orderRepository.save(any(Orders.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderDTO cancelled = orderService.cancelOrderByUser("ord_cancel_1", "user_1");

        assertEquals("Cancelled", cancelled.getStatus());
        assertEquals(13, product.getStock());
        verify(productRepository).save(product);
    }
}
