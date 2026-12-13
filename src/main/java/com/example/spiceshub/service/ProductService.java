package com.example.spiceshub.service;

import com.example.spiceshub.model.Product;
import com.example.spiceshub.web.ApiException;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

@Service
public class ProductService {

    static final String PRODUCTS = "spices";

    private final Firestore db;

    public ProductService(Firestore db) {
        this.db = db;
    }

    /** Admins see everything; everyone else only published products. */
    public List<Product> getAll(boolean includeUnpublished) throws ExecutionException, InterruptedException {
        List<Product> products = new ArrayList<>();
        for (QueryDocumentSnapshot doc : db.collection(PRODUCTS).get().get().getDocuments()) {
            Product p = doc.toObject(Product.class);
            p.setId(doc.getId());
            if (includeUnpublished || p.isIspublished()) products.add(p);
        }
        return products;
    }

    public String create(Product product) throws ExecutionException, InterruptedException {
        validate(product);
        product.setId(null);
        return db.collection(PRODUCTS).add(product).get().getId();
    }

    public String update(String id, Product product) throws ExecutionException, InterruptedException {
        validate(product);
        DocumentReference ref = db.collection(PRODUCTS).document(id);
        if (!ref.get().get().exists()) throw ApiException.notFound("Product not found.");
        product.setId(null);
        return ref.set(product).get().getUpdateTime().toString();
    }

    public void delete(String id) throws ExecutionException, InterruptedException {
        DocumentReference ref = db.collection(PRODUCTS).document(id);
        if (!ref.get().get().exists()) throw ApiException.notFound("Product not found.");
        ref.delete().get();
    }

    DocumentReference ref(String id) {
        return db.collection(PRODUCTS).document(id);
    }

    static Product fromSnapshot(DocumentSnapshot doc) {
        if (doc == null || !doc.exists()) return null;
        Product p = doc.toObject(Product.class);
        if (p != null) p.setId(doc.getId());
        return p;
    }

    /** Server-side price (whole rupees) for a product's variant weight, or null if no such variant. */
    static Long priceFor(Product product, String weight) {
        if (product == null || weight == null) return null;
        String wanted = normalizeWeight(weight);
        for (Map<String, Object> v : parseVariants(product.getVariant())) {
            Object w = v.get("weight");
            if (w != null && normalizeWeight(w.toString()).equals(wanted)) {
                return Validation.rupees(v.get("price"));
            }
        }
        return null;
    }

    private static String normalizeWeight(String w) {
        return w.replaceAll("\\s+", "").toLowerCase();
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> parseVariants(String json) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (json == null || json.isBlank()) return result;
        try {
            for (Object o : JsonParserFactory.getJsonParser().parseList(json)) {
                if (o instanceof Map<?, ?> m) result.add((Map<String, Object>) m);
            }
        } catch (IllegalArgumentException e) { // includes JsonParseException
            return new ArrayList<>();
        }
        return result;
    }

    private static void validate(Product p) {
        if (p == null) throw ApiException.badRequest("Missing product details.");
        p.setProductname(Validation.required(p.getProductname(), "Product name", 200));
        p.setCategory(Validation.optional(p.getCategory(), "Category", 100));
        if (p.getImages() != null && p.getImages().length() > 900_000) {
            throw ApiException.badRequest("Product image is too large (max ~650 KB).");
        }
        if (p.isIspublished()) {
            List<Map<String, Object>> variants = parseVariants(p.getVariant());
            if (variants.isEmpty()) throw ApiException.badRequest("Add at least one variant with a weight and price.");
            for (Map<String, Object> v : variants) {
                Object w = v.get("weight");
                if (w == null || w.toString().isBlank()) throw ApiException.badRequest("Every variant needs a weight.");
                if (Validation.rupees(v.get("price")) == null) {
                    throw ApiException.badRequest("Variant " + w + " needs a price greater than zero.");
                }
            }
        }
    }
}
