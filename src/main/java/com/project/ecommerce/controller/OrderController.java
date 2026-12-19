package com.project.ecommerce.controller;

import com.project.ecommerce.dto.OrderDTO;
import com.project.ecommerce.model.OrderRequest;
import com.project.ecommerce.service.OrderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/orders")
@CrossOrigin("*")
public class OrderController {

    @Autowired
    private OrderService orderService;

    @PostMapping("/place/{userId}")
    public ResponseEntity<OrderDTO> placeOrder(@PathVariable String userId, @RequestBody OrderRequest orderRequest) {
        OrderDTO order = orderService.placeOrder(
                userId,
                orderRequest.getProductQuantities(),
                orderRequest.getTotalAmount(),
                orderRequest.getRazorpay_payment_id(),
                orderRequest.getRazorpay_order_id(),
                orderRequest.getRazorpay_signature(),
                orderRequest.getShippingAddress(),
                orderRequest.getContactPhone()
        );
        return ResponseEntity.ok(order);
    }

    @PostMapping("/place-cod/{userId}")
    public ResponseEntity<OrderDTO> placeCodOrder(@PathVariable String userId, @RequestBody OrderRequest orderRequest) {
        OrderDTO order = orderService.placeCodOrder(
                userId,
                orderRequest.getProductQuantities(),
                orderRequest.getTotalAmount(),
                orderRequest.getShippingAddress(),
                orderRequest.getContactPhone()
        );
        return ResponseEntity.ok(order);
    }

    @GetMapping("/all-orders")
    public ResponseEntity<List<OrderDTO>> getAllOrders(
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        return ResponseEntity.ok(orderService.getAllOrdersForAdmin(userId));
    }

    @PutMapping("/{orderId}/status")
    public ResponseEntity<OrderDTO> updateOrderStatus(
            @PathVariable String orderId,
            @RequestBody Map<String, String> payload,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        return ResponseEntity.ok(orderService.updateOrderStatus(orderId, payload.get("status"), userId));
    }

    @PutMapping("/{orderId}/cancel")
    public ResponseEntity<OrderDTO> cancelOrder(
            @PathVariable String orderId,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        return ResponseEntity.ok(orderService.cancelOrderByUser(orderId, userId));
    }

    @PostMapping("/admin/create")
    @SuppressWarnings("unchecked")
    public ResponseEntity<OrderDTO> createOrderForAdmin(
            @RequestBody Map<String, Object> payload,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        String customerEmail = payload.get("customerEmail") instanceof String emailStr ? emailStr : null;
        String status = payload.get("status") instanceof String statusStr ? statusStr : "Confirmed";

        Map<String, Integer> productQuantities = new LinkedHashMap<>();
        Object rawQuantities = payload.get("productQuantities");
        if (rawQuantities instanceof Map<?, ?> rawMap) {
            for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
                if (entry.getKey() != null && entry.getValue() instanceof Number num) {
                    productQuantities.put(String.valueOf(entry.getKey()), num.intValue());
                }
            }
        }

        return ResponseEntity.ok(orderService.createOrderForAdmin(userId, customerEmail, productQuantities, status));
    }

    @GetMapping("/user/{userId}")
    public ResponseEntity<List<OrderDTO>> getOrderByUser(@PathVariable String userId) {
        return ResponseEntity.ok(orderService.getOrderByUser(userId));
    }
}