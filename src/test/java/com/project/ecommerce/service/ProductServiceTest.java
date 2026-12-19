package com.project.ecommerce.service;

import com.project.ecommerce.exception.ResourceNotFoundException;
import com.project.ecommerce.model.Product;
import com.project.ecommerce.model.User;
import com.project.ecommerce.repo.ProductRepository;
import com.project.ecommerce.repo.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private ProductService productService;

    private User adminUser;
    private User regularUser;
    private Product sampleProduct;

    @BeforeEach
    void setUp() {
        adminUser = new User();
        adminUser.setId("admin_1");
        adminUser.setRole("ADMIN");

        regularUser = new User();
        regularUser.setId("user_1");
        regularUser.setRole("USER");

        sampleProduct = new Product();
        sampleProduct.setId("prod_1");
        sampleProduct.setName("  Mechanical Keyboard  ");
        sampleProduct.setDescription("  Tactile switches  ");
        sampleProduct.setPrice(2499.0);
        sampleProduct.setStock(15);
        sampleProduct.setCategory("Electronics");
        sampleProduct.setImageUrl(" https://example.com/kb.jpg ");
    }

    @Test
    @DisplayName("Should allow admin to add product and sanitize fields")
    void testAddProduct_Success() {
        when(userRepository.findById("admin_1")).thenReturn(Optional.of(adminUser));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            p.setId("prod_new");
            return p;
        });

        Product saved = productService.addProduct(sampleProduct, "admin_1");

        assertEquals("prod_new", saved.getId());
        assertEquals("Mechanical Keyboard", saved.getName());
        assertEquals("Tactile switches", saved.getDescription());
        assertEquals("https://example.com/kb.jpg", saved.getImageUrl());
    }

    @Test
    @DisplayName("Should reject non-admin user when adding product")
    void testAddProduct_RejectsNonAdmin() {
        when(userRepository.findById("user_1")).thenReturn(Optional.of(regularUser));

        assertThrows(SecurityException.class, () -> productService.addProduct(sampleProduct, "user_1"));
        verify(productRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should allow admin to update existing product")
    void testUpdateProduct_Success() {
        Product existing = new Product();
        existing.setId("prod_1");
        existing.setName("Old Name");
        existing.setPrice(100.0);
        existing.setStock(2);
        existing.setCategory("Electronics");

        when(userRepository.findById("admin_1")).thenReturn(Optional.of(adminUser));
        when(productRepository.findById("prod_1")).thenReturn(Optional.of(existing));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        Product updated = productService.updateProduct("prod_1", sampleProduct, "admin_1");

        assertEquals("Mechanical Keyboard", updated.getName());
        assertEquals(2499.0, updated.getPrice());
        assertEquals(15, updated.getStock());
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when deleting unknown product")
    void testDeleteProduct_NotFound() {
        when(userRepository.findById("admin_1")).thenReturn(Optional.of(adminUser));
        when(productRepository.existsById("missing")).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> productService.deleteProduct("missing", "admin_1"));
        verify(productRepository, never()).deleteById(anyString());
    }
}
