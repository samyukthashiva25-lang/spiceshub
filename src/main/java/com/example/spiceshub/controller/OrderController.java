package com.example.spiceshub.controller;

import com.example.spiceshub.security.Auth;
import com.example.spiceshub.service.OrderService;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orders;

    public OrderController(OrderService orders) {
        this.orders = orders;
    }

    @GetMapping
    public List<Map<String, Object>> getAll() throws ExecutionException, InterruptedException {
        Auth.requireAdmin();
        return orders.getAll();
    }

    /** A vendor's order history, shaped for the mobile app. */
    @GetMapping("/user/{uid}")
    public List<Map<String, Object>> getForUser(@PathVariable String uid) throws ExecutionException, InterruptedException {
        Auth.requireSelfOrAdmin(uid);
        return orders.getForUser(uid).stream().map(o -> {
            Map<String, Object> m = new HashMap<>();
            m.put("orderId", o.get("orderId"));
            m.put("status", o.get("status"));
            m.put("amount", o.get("totalAmount"));
            m.put("subtotal", o.get("subtotal"));
            m.put("taxAmount", o.get("taxAmount"));
            m.put("items", o.get("items"));
            m.put("shippingAddress", o.get("shippingAddress"));
            m.put("paymentMethod", o.get("paymentMethod"));
            m.put("date", o.get("timestamp") != null ? o.get("timestamp").toString() : "N/A");
            return m;
        }).toList();
    }

    @PatchMapping("/{orderId}/status")
    public Map<String, String> updateStatus(@PathVariable String orderId, @RequestParam String status)
            throws ExecutionException, InterruptedException {
        Auth.requireAdmin();
        orders.updateStatus(orderId, status);
        return Map.of("message", "Order status updated.", "orderId", orderId, "status", status.trim().toUpperCase());
    }

    /** Body: {shippingAddress, paymentMethod: "COD" | "CREDIT_LIMIT"}. */
    @PostMapping("/checkout/{uid}")
    public Map<String, Object> checkout(@PathVariable String uid, @RequestBody Map<String, String> body)
            throws ExecutionException, InterruptedException {
        Auth.requireSelf(uid);
        Map<String, String> b = body == null ? Map.of() : body;
        return orders.checkout(uid, b.get("shippingAddress"), b.get("paymentMethod"));
    }
}
