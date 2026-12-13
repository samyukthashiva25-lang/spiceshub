package com.example.spiceshub.controller;

import com.example.spiceshub.model.Cart;
import com.example.spiceshub.security.Auth;
import com.example.spiceshub.service.CartService;
import com.example.spiceshub.web.ApiException;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.concurrent.ExecutionException;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService carts;

    public CartController(CartService carts) {
        this.carts = carts;
    }

    @GetMapping("/{uid}")
    public Cart get(@PathVariable String uid) throws ExecutionException, InterruptedException {
        Auth.requireSelfOrAdmin(uid);
        return carts.getCart(uid);
    }

    /** Body: {productId, selectedWeight, quantity}. Any client-sent price is ignored. */
    @PostMapping("/{uid}/add")
    public Cart add(@PathVariable String uid, @RequestBody Map<String, Object> body)
            throws ExecutionException, InterruptedException {
        Auth.requireSelf(uid);
        return carts.addItem(uid, field(body, "productId"), field(body, "selectedWeight"), quantity(body, 1));
    }

    /** Body: {productId, selectedWeight, quantity}. Quantity 0 removes the line. */
    @PutMapping("/{uid}/update")
    public Cart update(@PathVariable String uid, @RequestBody Map<String, Object> body)
            throws ExecutionException, InterruptedException {
        Auth.requireSelf(uid);
        if (body == null || body.get("quantity") == null) throw ApiException.badRequest("Missing quantity.");
        return carts.setQuantity(uid, field(body, "productId"), field(body, "selectedWeight"), quantity(body, 0));
    }

    @DeleteMapping("/{uid}/clear")
    public Cart clear(@PathVariable String uid) throws ExecutionException, InterruptedException {
        Auth.requireSelf(uid);
        return carts.clear(uid);
    }

    /** Accepts camelCase or all-lowercase keys (older app builds send lowercase). */
    private static String field(Map<String, Object> body, String camelKey) {
        if (body == null) return null;
        Object v = body.containsKey(camelKey) ? body.get(camelKey) : body.get(camelKey.toLowerCase());
        return v == null ? null : v.toString().trim();
    }

    private static long quantity(Map<String, Object> body, long fallback) {
        Object raw = body == null ? null : body.get("quantity");
        if (raw == null) return fallback;
        if (raw instanceof Number n) {
            if (n.doubleValue() != Math.floor(n.doubleValue())) throw ApiException.badRequest("Quantity must be a whole number.");
            return n.longValue();
        }
        try {
            return Long.parseLong(raw.toString().trim());
        } catch (NumberFormatException e) {
            throw ApiException.badRequest("Quantity must be a whole number.");
        }
    }
}
