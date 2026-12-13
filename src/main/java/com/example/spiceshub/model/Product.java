package com.example.spiceshub.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.google.cloud.firestore.annotation.DocumentId;
import com.google.cloud.firestore.annotation.IgnoreExtraProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@IgnoreExtraProperties
@JsonIgnoreProperties(ignoreUnknown = true)
public class Product {
    @DocumentId
    private String id;           // Firestore document ID (used as the cart's productid)

    private String productid;    // Human-facing SKU
    private String productname;
    private String category;
    private String description;
    private String images;       // URL or data: URL
    private boolean ispublished;
    private String status;       // ACTIVE or DRAFT
    private String tags;
    private String variant;      // JSON array: [{type, weight, price, minOrder}]
}
