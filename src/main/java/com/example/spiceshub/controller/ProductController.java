package com.example.spiceshub.controller;

import com.example.spiceshub.model.Product;
import com.example.spiceshub.security.Auth;
import com.example.spiceshub.security.AuthPrincipal;
import com.example.spiceshub.service.ProductService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService products;

    public ProductController(ProductService products) {
        this.products = products;
    }

    /** Public. Unpublished products are only returned to admins. */
    @GetMapping("/all")
    public List<Product> getAll() throws ExecutionException, InterruptedException {
        boolean admin = Auth.current().map(AuthPrincipal::isAdmin).orElse(false);
        return products.getAll(admin);
    }

    @PostMapping("/add")
    public ResponseEntity<Map<String, String>> add(@RequestBody Product product) throws ExecutionException, InterruptedException {
        Auth.requireAdmin();
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", products.create(product)));
    }

    @PutMapping("/update/{id}")
    public Map<String, String> update(@PathVariable String id, @RequestBody Product product)
            throws ExecutionException, InterruptedException {
        Auth.requireAdmin();
        String updatedTime = products.update(id, product);
        return Map.of("message", "Product updated.", "updatedTime", updatedTime);
    }

    @DeleteMapping("/delete/{id}")
    public Map<String, String> delete(@PathVariable String id) throws ExecutionException, InterruptedException {
        Auth.requireAdmin();
        products.delete(id);
        return Map.of("message", "Product deleted.");
    }
}
