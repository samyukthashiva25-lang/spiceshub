package com.example.spiceshub.service;

import com.example.spiceshub.model.Cart;
import com.example.spiceshub.model.CartItem;
import com.example.spiceshub.model.Product;
import com.example.spiceshub.web.ApiException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PricingAndValidationTest {

    private static Product product(String variantJson) {
        Product p = new Product();
        p.setProductname("Turmeric");
        p.setIspublished(true);
        p.setVariant(variantJson);
        return p;
    }

    @Test
    void priceComesFromMatchingVariantWeight() {
        Product p = product("[{\"type\":\"Loose\",\"weight\":\"1kg\",\"price\":\"250\"},{\"type\":\"Pack\",\"weight\":\"500 g\",\"price\":130}]");
        assertEquals(250L, ProductService.priceFor(p, "1kg"));
        assertEquals(250L, ProductService.priceFor(p, " 1 KG "));
        assertEquals(130L, ProductService.priceFor(p, "500g"));
        assertNull(ProductService.priceFor(p, "2kg"));
    }

    @Test
    void malformedVariantsYieldNoPrice() {
        assertNull(ProductService.priceFor(product("not json"), "1kg"));
        assertNull(ProductService.priceFor(product(null), "1kg"));
        assertNull(ProductService.priceFor(product("[{\"weight\":\"1kg\",\"price\":\"abc\"}]"), "1kg"));
        assertNull(ProductService.priceFor(product("[{\"weight\":\"1kg\",\"price\":0}]"), "1kg"));
    }

    @Test
    void rupeesParsing() {
        assertEquals(120L, Validation.rupees("₹120"));
        assertEquals(121L, Validation.rupees("120.50"));
        assertEquals(99L, Validation.rupees(99));
        assertNull(Validation.rupees("-"));
        assertNull(Validation.rupees("1.2.3"));
        assertNull(Validation.rupees(null));
    }

    @Test
    void phoneNormalization() {
        assertEquals("9876543210", Validation.phone("+91 98765-43210"));
        assertEquals("9876543210", Validation.phone("09876543210"));
        assertThrows(ApiException.class, () -> Validation.phone("12345"));
        assertThrows(ApiException.class, () -> Validation.phone(null));
    }

    @Test
    void gstAndEmail() {
        assertEquals("N/A", Validation.gst(""));
        assertEquals("27AAPFU0939F1ZV", Validation.gst("27aapfu0939f1zv"));
        assertThrows(ApiException.class, () -> Validation.gst("BAD"));
        assertEquals("a@b.co", Validation.email(" A@B.co "));
        assertNull(Validation.email(""));
        assertThrows(ApiException.class, () -> Validation.email("nope"));
    }

    @Test
    void passwordRules() {
        assertThrows(ApiException.class, () -> Validation.password("short"));
        assertThrows(ApiException.class, () -> Validation.password(null));
        assertDoesNotThrow(() -> Validation.password("longenough"));
    }

    @Test
    void cartRecalculatesSubtotals() {
        List<CartItem> items = new ArrayList<>();
        items.add(new CartItem("p1", "A", "1kg", 250, 3, null, 0));
        items.add(new CartItem("p2", "B", "500g", 130, 2, null, 999));
        Cart cart = new Cart("u", items, 0, 0);
        cart.recalculate();
        assertEquals(750L, items.get(0).getSubtotal());
        assertEquals(260L, items.get(1).getSubtotal());
        assertEquals(1010L, cart.getTotalprice());
    }
}
