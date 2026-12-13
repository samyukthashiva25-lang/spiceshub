package com.example.spiceshub.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.google.cloud.firestore.annotation.IgnoreExtraProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@IgnoreExtraProperties
@JsonIgnoreProperties(ignoreUnknown = true)
public class CartItem {
    private String productid;      // Product document ID
    private String productname;
    private String selectedweight;
    private long priceperunit;     // Whole rupees, set by the server from the product variant
    private long quantity;
    private String imagepath;
    private long subtotal;
}
