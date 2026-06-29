package com.demo.aidevsecops;

import com.demo.aidevsecops.model.Product;
import com.demo.aidevsecops.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AiDevsecopsApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductService productService;

    @Test
    void contextLoads() {
        assertThat(productService).isNotNull();
    }

    @Test
    void getAllProducts_returns200() throws Exception {
        mockMvc.perform(get("/api/products"))
               .andExpect(status().isOk())
               .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    void getProductById_returnsProduct() throws Exception {
        mockMvc.perform(get("/api/products/1"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void getProductById_notFound_returns404() throws Exception {
        mockMvc.perform(get("/api/products/9999"))
               .andExpect(status().isNotFound());
    }

    @Test
    void createProduct_returns201() throws Exception {
        String body = """
                {"name": "Monitor", "price": 299.99}
                """;
        mockMvc.perform(post("/api/products")
                       .contentType(MediaType.APPLICATION_JSON)
                       .content(body))
               .andExpect(status().isCreated())
               .andExpect(jsonPath("$.name").value("Monitor"));
    }

    @Test
    void createProduct_blankName_returns400() throws Exception {
        String body = """
                {"name": "", "price": 10.0}
                """;
        mockMvc.perform(post("/api/products")
                       .contentType(MediaType.APPLICATION_JSON)
                       .content(body))
               .andExpect(status().isBadRequest());
    }

    @Test
    void deleteProduct_returns204() throws Exception {
        Product p = productService.save(new Product(null, "Temp", 1.0));
        mockMvc.perform(delete("/api/products/" + p.getId()))
               .andExpect(status().isNoContent());
    }

    @Test
    void healthEndpoint_returns200() throws Exception {
        mockMvc.perform(get("/actuator/health"))
               .andExpect(status().isOk());
    }
}
