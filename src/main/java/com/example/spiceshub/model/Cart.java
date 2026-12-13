package com.example.spiceshub.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.google.cloud.firestore.annotation.DocumentId;
import com.google.cloud.firestore.annotation.IgnoreExtraProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@IgnoreExtraProperties
@JsonIgnoreProperties(ignoreUnknown = true)
public class Cart {
    @DocumentId
    private String uid;              // Same as the owning user's UID
    private List<CartItem> items = new ArrayList<>();
    private long totalprice;         // Pre-tax subtotal in whole rupees
    private long updatedat;          // Epoch millis

    public static Cart empty(String uid) {
        return new Cart(uid, new ArrayList<>(), 0L, System.currentTimeMillis());
    }

    public void recalculate() {
        if (items == null) items = new ArrayList<>();
        long total = 0;
        for (CartItem item : items) {
            item.setSubtotal(Math.multiplyExact(item.getQuantity(), item.getPriceperunit()));
            total = Math.addExact(total, item.getSubtotal());
        }
        totalprice = total;
        updatedat = System.currentTimeMillis();
    }
}
