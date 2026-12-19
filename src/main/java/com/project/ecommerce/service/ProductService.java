package com.project.ecommerce.service;

import com.project.ecommerce.exception.ResourceNotFoundException;
import com.project.ecommerce.model.Product;
import com.project.ecommerce.model.User;
import com.project.ecommerce.repo.ProductRepository;
import com.project.ecommerce.repo.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ProductService {

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserRepository userRepository; // Needed here to verify admin role

    private void requireAdmin(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            throw new SecurityException("Unauthorized: Missing User Identification Header");
        }

        User user = userRepository.findById(userId).orElse(null);
        if (user == null || !"ADMIN".equals(user.getRole())) {
            throw new SecurityException("Forbidden: Access denied. Only admins can manage products.");
        }
    }

    private void validateAndApplyFields(Product target, Product source) {
        if (source == null || source.getName() == null || source.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("Product name is required.");
        }
        if (!Double.isFinite(source.getPrice()) || source.getPrice() <= 0) {
            throw new IllegalArgumentException("Product price must be greater than zero.");
        }
        if (source.getStock() < 0) {
            throw new IllegalArgumentException("Product stock cannot be negative.");
        }
        if (source.getCategory() == null || source.getCategory().trim().isEmpty()) {
            throw new IllegalArgumentException("Product category is required.");
        }

        target.setName(source.getName().trim());
        target.setDescription(source.getDescription() != null ? source.getDescription().trim() : "");
        target.setPrice(source.getPrice());
        target.setStock(source.getStock());
        target.setCategory(source.getCategory().trim());
        target.setImageUrl(source.getImageUrl() != null ? source.getImageUrl().trim() : "");
    }

    public Product addProduct(Product product, String userId) {
        requireAdmin(userId);
        Product sanitized = new Product();
        validateAndApplyFields(sanitized, product);
        return productRepository.save(sanitized);
    }

    public Product updateProduct(String id, Product updatedProduct, String userId) {
        requireAdmin(userId);
        Product existing = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + id));
        validateAndApplyFields(existing, updatedProduct);
        return productRepository.save(existing);
    }

    public List<Product> getAllProducts() {
        return productRepository.findAll();
    }

    public Product getProductById(String id) {
        return productRepository.findById(id).orElse(null);
    }

    public void deleteProduct(String id, String userId) {
        requireAdmin(userId);
        if (!productRepository.existsById(id)) {
            throw new ResourceNotFoundException("Product not found with id: " + id);
        }
        productRepository.deleteById(id);
    }
}