package com.project.ecommerce.controller;

import com.project.ecommerce.service.PaymentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/payment")
@CrossOrigin("*")
public class PaymentController {

    @Autowired
    private PaymentService paymentService;

    @PostMapping("/create-order")
    public ResponseEntity<?> createOrder(@RequestBody Map<String, Object> data) {
        try {
            Object rawAmount = data.get("amount");
            if (!(rawAmount instanceof Number amountNumber)) {
                return ResponseEntity.badRequest().body(Map.of("message", "Valid order amount is required."));
            }

            double amount = amountNumber.doubleValue();
            long amountInPaise = Math.round(amount * 100.0);
            if (amountInPaise <= 0) {
                return ResponseEntity.badRequest().body(Map.of("message", "Order amount must be greater than zero."));
            }

            String orderId = paymentService.createRazorpayOrder(amount);

            return ResponseEntity.ok(Map.of(
                    "id", orderId,
                    "key", paymentService.getRazorpayKeyId(),
                    "amountInPaise", amountInPaise
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(Map.of("message", "Payment initiation failed: " + e.getMessage()));
        }
    }
}
