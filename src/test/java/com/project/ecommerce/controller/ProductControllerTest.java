package com.project.ecommerce.controller;

import com.project.ecommerce.model.Product;
import com.project.ecommerce.service.ProductService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class ProductControllerTest {

    private MockMvc mockMvc;

    @Mock
    private ProductService productService;

    @InjectMocks
    private ProductController productController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(productController).build();
    }

    @Test
    @DisplayName("POST /products/add - Should forward X-User-Id and return created product")
    void testAddProduct() throws Exception {
        Product created = new Product();
        created.setId("prod_1");
        created.setName("USB-C Hub");
        created.setPrice(1499.0);
        created.setStock(20);
        created.setCategory("Electronics");

        when(productService.addProduct(any(Product.class), eq("admin_1"))).thenReturn(created);

        String json = """
            {
                "name": "USB-C Hub",
                "description": "7-in-1 hub",
                "price": 1499,
                "stock": 20,
                "category": "Electronics"
            }
            """;

        mockMvc.perform(post("/products/add")
                        .header("X-User-Id", "admin_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("prod_1"))
                .andExpect(jsonPath("$.name").value("USB-C Hub"));
    }

    @Test
    @DisplayName("PUT /products/{id} - Should update product for admin")
    void testUpdateProduct() throws Exception {
        Product updated = new Product();
        updated.setId("prod_1");
        updated.setName("USB-C Hub Pro");
        updated.setPrice(1999.0);
        updated.setStock(12);
        updated.setCategory("Electronics");

        when(productService.updateProduct(eq("prod_1"), any(Product.class), eq("admin_1"))).thenReturn(updated);

        String json = """
            {
                "name": "USB-C Hub Pro",
                "description": "Updated hub",
                "price": 1999,
                "stock": 12,
                "category": "Electronics"
            }
            """;

        mockMvc.perform(put("/products/{id}", "prod_1")
                        .header("X-User-Id", "admin_1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("USB-C Hub Pro"))
                .andExpect(jsonPath("$.price").value(1999.0));
    }

    @Test
    @DisplayName("DELETE /products/{id} - Should delete product for admin")
    void testDeleteProduct() throws Exception {
        mockMvc.perform(delete("/products/{id}", "prod_1")
                        .header("X-User-Id", "admin_1"))
                .andExpect(status().isNoContent());

        verify(productService).deleteProduct("prod_1", "admin_1");
    }
}
