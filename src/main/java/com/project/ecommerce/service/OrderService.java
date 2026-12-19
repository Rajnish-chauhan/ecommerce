package com.project.ecommerce.service;

import com.project.ecommerce.dto.OrderDTO;
import com.project.ecommerce.dto.OrderItemDTO;
import com.project.ecommerce.exception.ResourceNotFoundException;
import com.project.ecommerce.model.OrderItem;
import com.project.ecommerce.model.Orders;
import com.project.ecommerce.model.Product;
import com.project.ecommerce.model.User;
import com.project.ecommerce.repo.OrderRepository;
import com.project.ecommerce.repo.ProductRepository;
import com.project.ecommerce.repo.UserRepository;
import com.razorpay.Utils;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class OrderService {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private EmailService emailService;

    @Autowired
    private OrderRepository orderRepository;

    private static final Map<String, String> ALLOWED_ORDER_STATUSES = Map.of(
            "confirmed", "Confirmed",
            "processing", "Processing",
            "shipped", "Shipped",
            "delivered", "Delivered",
            "cancelled", "Cancelled"
    );

    // Inject Razorpay secret with safe fallbacks to prevent placeholder resolution failures
    @Value("${razorpay.key.secret:${RAZORPAY_KEY_SECRET:${RAZORPAY_SECRET_PROD:${RAZORPAY_SECRET_TEST:dummy_secret}}}}")
    private String razorpaySecret;

    private void requireAdmin(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            throw new SecurityException("Unauthorized: Missing User Identification Header");
        }
        User user = userRepository.findById(userId).orElse(null);
        if (user == null || !"ADMIN".equals(user.getRole())) {
            throw new SecurityException("Forbidden: Access denied. Only admins can manage orders.");
        }
    }

    private String normalizeOrderStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.trim().isEmpty()) {
            return "Confirmed";
        }
        String normalized = ALLOWED_ORDER_STATUSES.get(rawStatus.trim().toLowerCase());
        if (normalized == null) {
            throw new IllegalArgumentException("Invalid order status. Allowed: Confirmed, Processing, Shipped, Delivered, Cancelled.");
        }
        return normalized;
    }

    public OrderDTO placeOrder(String userId, Map<String, Integer> productQuantities, double totalAmount,
                               String paymentId, String razorpayOrderId, String signature) {
        return placeOrder(userId, productQuantities, totalAmount, paymentId, razorpayOrderId, signature, null, null);
    }

    public OrderDTO placeOrder(String userId, Map<String, Integer> productQuantities, double totalAmount,
                               String paymentId, String razorpayOrderId, String signature,
                               String shippingAddress, String contactPhone) {

        if (razorpayOrderId == null || razorpayOrderId.trim().isEmpty()
                || paymentId == null || paymentId.trim().isEmpty()
                || signature == null || signature.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing payment verification parameters.");
        }

        if (productQuantities == null || productQuantities.isEmpty()) {
            throw new IllegalArgumentException("Order must contain at least one product.");
        }

        if (orderRepository.existsByRazorpayOrderId(razorpayOrderId)) {
            throw new IllegalArgumentException("Order has already been processed for this transaction.");
        }

        try {
            JSONObject options = new JSONObject();
            options.put("razorpay_order_id", razorpayOrderId);
            options.put("razorpay_payment_id", paymentId);
            options.put("razorpay_signature", signature);

            boolean isValid = Utils.verifyPaymentSignature(options, razorpaySecret);
            if (!isValid) {
                throw new SecurityException("Payment signature verification failed.");
            }
        } catch (SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new SecurityException("Payment validation failed.", e);
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        String resolvedAddress = firstNonBlank(shippingAddress, user.getAddress());
        String resolvedPhone = firstNonBlank(contactPhone, user.getPhoneNumber());
        Double expectedTotal = totalAmount > 0 ? totalAmount : null;
        return buildAndSaveOrder(user, productQuantities, "Confirmed", razorpayOrderId, expectedTotal,
                "RAZORPAY", resolvedAddress, resolvedPhone);
    }

    public OrderDTO placeCodOrder(String userId, Map<String, Integer> productQuantities, double totalAmount,
                                  String shippingAddress, String contactPhone) {
        if (productQuantities == null || productQuantities.isEmpty()) {
            throw new IllegalArgumentException("Order must contain at least one product.");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        String resolvedAddress = firstNonBlank(shippingAddress, user.getAddress());
        if (resolvedAddress == null) {
            throw new IllegalArgumentException("Shipping address is required for Cash on Delivery.");
        }
        String resolvedPhone = firstNonBlank(contactPhone, user.getPhoneNumber());
        Double expectedTotal = totalAmount > 0 ? totalAmount : null;

        return buildAndSaveOrder(user, productQuantities, "Confirmed", "cod_" + UUID.randomUUID(), expectedTotal,
                "COD", resolvedAddress, resolvedPhone);
    }

    public OrderDTO createOrderForAdmin(String adminUserId, String customerEmail, Map<String, Integer> productQuantities, String status) {
        requireAdmin(adminUserId);
        if (customerEmail == null || customerEmail.trim().isEmpty()) {
            throw new IllegalArgumentException("Customer email is required.");
        }
        User customer = userRepository.findByEmail(customerEmail.trim().toLowerCase());
        if (customer == null) {
            throw new ResourceNotFoundException("No registered customer found with email: " + customerEmail.trim());
        }
        String resolvedStatus = normalizeOrderStatus(status);
        return buildAndSaveOrder(customer, productQuantities, resolvedStatus, "admin_" + UUID.randomUUID(), null,
                "ADMIN", firstNonBlank(customer.getAddress(), null), firstNonBlank(customer.getPhoneNumber(), null));
    }

    private OrderDTO buildAndSaveOrder(User user, Map<String, Integer> productQuantities,
                                       String status, String razorpayOrderId, Double expectedTotal,
                                       String paymentMethod, String shippingAddress, String contactPhone) {
        if (productQuantities == null || productQuantities.isEmpty()) {
            throw new IllegalArgumentException("Order must contain at least one product.");
        }

        // Pass 1: validate all items, stock, and expected total before mutating inventory
        record ValidatedLine(Product product, int quantity) {}
        List<ValidatedLine> validatedLines = new ArrayList<>();
        List<OrderItem> orderItems = new ArrayList<>();
        List<OrderItemDTO> orderItemDTOS = new ArrayList<>();
        double computedTotal = 0.0;

        for (Map.Entry<String, Integer> entry : productQuantities.entrySet()) {
            String productId = entry.getKey();
            if (productId == null || productId.trim().isEmpty()) {
                throw new IllegalArgumentException("Product identifier cannot be empty.");
            }
            Integer requestedQuantityObj = entry.getValue();
            if (requestedQuantityObj == null || requestedQuantityObj <= 0) {
                throw new IllegalArgumentException("Product quantity must be at least 1.");
            }
            int requestedQuantity = requestedQuantityObj;

            Product product = productRepository.findById(productId)
                    .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + productId));

            if (product.getStock() < requestedQuantity) {
                throw new IllegalArgumentException("Insufficient stock for product: " + product.getName());
            }

            computedTotal += product.getPrice() * requestedQuantity;
            validatedLines.add(new ValidatedLine(product, requestedQuantity));

            OrderItem orderItem = new OrderItem();
            orderItem.setProduct(product);
            orderItem.setQuantity(requestedQuantity);
            orderItems.add(orderItem);

            orderItemDTOS.add(new OrderItemDTO(product.getName(), product.getPrice(), requestedQuantity));
        }

        if (expectedTotal != null && Math.abs(computedTotal - expectedTotal) > 0.01) {
            throw new IllegalArgumentException("Order total mismatch. Please refresh your cart and try again.");
        }

        // Pass 2: deduct stock and save products only after full validation passes
        boolean deductStock = !"Cancelled".equalsIgnoreCase(status);
        if (deductStock) {
            for (ValidatedLine line : validatedLines) {
                Product product = line.product();
                product.setStock(product.getStock() - line.quantity());
                productRepository.save(product);
            }
        }

        Orders order = new Orders();
        order.setUser(user);
        order.setOrderDate(new Date());
        order.setStatus(status);
        order.setRazorpayOrderId(razorpayOrderId);
        order.setPaymentMethod(paymentMethod);
        order.setShippingAddress(shippingAddress);
        order.setContactPhone(contactPhone);
        order.setCustomerName(user.getName());
        order.setCustomerEmail(user.getEmail());
        order.setTotalAmount(computedTotal);
        order.setOrderItems(orderItems);
        Orders savedOrder = orderRepository.save(order);

        try {
            emailService.sendOrderConfirmationEmail(user.getEmail(), user.getName(), savedOrder.getId(), savedOrder.getTotalAmount());
            emailService.sendOrderAlertToAdmin(user.getEmail(), user.getName(), savedOrder.getId(), savedOrder.getTotalAmount());
        } catch (Exception e) {
            System.err.println("Email notification failed: " + e.getMessage());
        }

        return convertToDTO(savedOrder, orderItemDTOS);
    }

    public List<OrderDTO> getAllOrders() {
        return orderRepository.findAll().stream()
                .sorted(Comparator.comparing(Orders::getOrderDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    public List<OrderDTO> getAllOrdersForAdmin(String userId) {
        requireAdmin(userId);
        return getAllOrders();
    }

    public OrderDTO updateOrderStatus(String orderId, String status, String adminUserId) {
        requireAdmin(adminUserId);
        String resolvedStatus = normalizeOrderStatus(status);
        Orders order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        String previousStatus = order.getStatus();
        adjustStockForStatusTransition(order, previousStatus, resolvedStatus);
        order.setStatus(resolvedStatus);
        Orders savedOrder = orderRepository.save(order);
        return convertToDTO(savedOrder);
    }

    public OrderDTO cancelOrderByUser(String orderId, String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            throw new SecurityException("Unauthorized: Missing User Identification Header");
        }
        Orders order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));

        if (order.getUser() == null || !userId.equals(order.getUser().getId())) {
            throw new SecurityException("Forbidden: You can only cancel your own orders.");
        }

        String currentStatus = order.getStatus() != null ? order.getStatus() : "Confirmed";
        if ("Cancelled".equalsIgnoreCase(currentStatus)) {
            throw new IllegalArgumentException("This order has already been cancelled.");
        }
        if ("Shipped".equalsIgnoreCase(currentStatus) || "Delivered".equalsIgnoreCase(currentStatus)) {
            throw new IllegalArgumentException("Orders that are already shipped or delivered cannot be cancelled.");
        }

        adjustStockForStatusTransition(order, currentStatus, "Cancelled");
        order.setStatus("Cancelled");
        Orders savedOrder = orderRepository.save(order);
        return convertToDTO(savedOrder);
    }

    private void adjustStockForStatusTransition(Orders order, String previousStatus, String nextStatus) {
        if (order.getOrderItems() == null || order.getOrderItems().isEmpty()) {
            return;
        }
        boolean wasCancelled = "Cancelled".equalsIgnoreCase(previousStatus);
        boolean willCancel = "Cancelled".equalsIgnoreCase(nextStatus);
        if (wasCancelled == willCancel) {
            return;
        }

        record StockDelta(Product product, int delta) {}
        List<StockDelta> changes = new ArrayList<>();
        for (OrderItem item : order.getOrderItems()) {
            if (item == null || item.getProduct() == null || item.getQuantity() <= 0) {
                continue;
            }
            Product snapshotProduct = item.getProduct();
            Product liveProduct = snapshotProduct.getId() != null
                    ? productRepository.findById(snapshotProduct.getId()).orElse(snapshotProduct)
                    : snapshotProduct;
            int delta = willCancel ? item.getQuantity() : -item.getQuantity();
            if (delta < 0 && liveProduct.getStock() < item.getQuantity()) {
                throw new IllegalArgumentException("Insufficient stock to reactivate order for product: " + liveProduct.getName());
            }
            changes.add(new StockDelta(liveProduct, delta));
        }

        for (StockDelta change : changes) {
            Product product = change.product();
            product.setStock(product.getStock() + change.delta());
            productRepository.save(product);
        }
    }

    public List<OrderDTO> getOrderByUser(String userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return orderRepository.findByUser(user).stream()
                .sorted(Comparator.comparing(Orders::getOrderDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    private OrderDTO convertToDTO(Orders orders) {
        List<OrderItemDTO> orderItems = orders.getOrderItems() == null
                ? Collections.emptyList()
                : orders.getOrderItems().stream()
                    .map(item -> {
                        Product product = item.getProduct();
                        String productName = product != null ? product.getName() : "Removed Product";
                        double productPrice = product != null ? product.getPrice() : 0.0;
                        return new OrderItemDTO(productName, productPrice, item.getQuantity());
                    })
                    .collect(Collectors.toList());
        return convertToDTO(orders, orderItems);
    }

    private OrderDTO convertToDTO(Orders orders, List<OrderItemDTO> orderItems) {
        String name = orders.getUser() != null
                ? orders.getUser().getName()
                : firstNonBlank(orders.getCustomerName(), "Unknown");
        String email = orders.getUser() != null
                ? orders.getUser().getEmail()
                : firstNonBlank(orders.getCustomerEmail(), "Unknown");

        OrderDTO dto = new OrderDTO(orders.getId(), orders.getTotalAmount(), orders.getStatus(), orders.getOrderDate(),
                name, email, orderItems);
        dto.setPaymentMethod(orders.getPaymentMethod());
        dto.setShippingAddress(orders.getShippingAddress());
        dto.setContactPhone(orders.getContactPhone());
        return dto;
    }

    private String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.trim().isEmpty()) {
            return primary.trim();
        }
        if (fallback != null && !fallback.trim().isEmpty()) {
            return fallback.trim();
        }
        return null;
    }
}