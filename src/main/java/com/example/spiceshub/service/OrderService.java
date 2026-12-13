package com.example.spiceshub.service;

import com.example.spiceshub.model.Cart;
import com.example.spiceshub.model.CartItem;
import com.example.spiceshub.model.Product;
import com.example.spiceshub.model.User;
import com.example.spiceshub.web.ApiException;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.Transaction;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;

@Service
public class OrderService {

    static final String ORDERS = "orders";

    public static final String PLACED = "PLACED";
    public static final String CONFIRMED = "CONFIRMED";
    public static final String DELIVERED = "DELIVERED";
    public static final String CANCELLED = "CANCELLED";
    private static final String LEGACY_PENDING = "PENDING";

    public static final String COD = "COD";
    public static final String CREDIT_LIMIT = "CREDIT_LIMIT";

    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            PLACED, Set.of(CONFIRMED, CANCELLED),
            CONFIRMED, Set.of(DELIVERED, CANCELLED),
            DELIVERED, Set.of(),
            CANCELLED, Set.of());

    private final Firestore db;
    private final CartService carts;
    private final ProductService products;
    private final BigDecimal taxRate;

    public OrderService(Firestore db, CartService carts, ProductService products,
                        @Value("${app.orders.tax-rate:0.05}") BigDecimal taxRate) {
        this.db = db;
        this.carts = carts;
        this.products = products;
        if (taxRate.signum() < 0 || taxRate.compareTo(BigDecimal.ONE) >= 0) {
            throw new IllegalStateException("app.orders.tax-rate must be in [0, 1)");
        }
        this.taxRate = taxRate;
    }

    /**
     * Atomically: re-prices the cart from current products, checks and deducts credit
     * (for CREDIT_LIMIT), writes the order and empties the cart. A second concurrent
     * checkout sees the emptied cart and fails, so orders are never duplicated.
     */
    public Map<String, Object> checkout(String uid, String shippingAddress, String paymentMethod)
            throws ExecutionException, InterruptedException {
        String method = paymentMethod == null ? "" : paymentMethod.trim().toUpperCase();
        if (!COD.equals(method) && !CREDIT_LIMIT.equals(method)) {
            throw ApiException.badRequest("Choose Cash on Delivery or Credit Limit.");
        }
        String address = Validation.trimToNull(shippingAddress);
        if (address == null) address = "Store Pickup";
        if (address.length() > 500) throw ApiException.badRequest("Shipping address is too long.");
        final String finalAddress = address;

        DocumentReference userRef = db.collection(UserService.USERS).document(uid);
        DocumentReference cartRef = carts.ref(uid);
        String orderId = "ORD_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        DocumentReference orderRef = db.collection(ORDERS).document(orderId);

        return db.runTransaction(tx -> {
            DocumentSnapshot userSnap = tx.get(userRef).get();
            if (!userSnap.exists()) throw ApiException.notFound("User not found.");
            String status = String.valueOf(userSnap.getString("status")).toUpperCase();
            if (!User.STATUS_APPROVED.equals(status)) {
                throw ApiException.forbidden("Your account is not approved for ordering.");
            }

            Cart cart = CartService.read(tx.get(cartRef).get(), uid);
            if (cart.getItems().isEmpty()) throw ApiException.badRequest("Your cart is empty.");

            List<CartItem> lines = new ArrayList<>();
            for (CartItem item : cart.getItems()) {
                Product product = ProductService.fromSnapshot(tx.get(products.ref(item.getProductid())).get());
                if (product == null || !product.isIspublished()) {
                    throw ApiException.conflict("\"" + item.getProductname() + "\" is no longer available. Remove it to continue.");
                }
                Long price = ProductService.priceFor(product, item.getSelectedweight());
                if (price == null) {
                    throw ApiException.conflict("\"" + item.getProductname() + " " + item.getSelectedweight()
                            + "\" is no longer available. Remove it to continue.");
                }
                if (item.getQuantity() < 1 || item.getQuantity() > CartService.MAX_QUANTITY) {
                    throw ApiException.badRequest("Invalid quantity for \"" + item.getProductname() + "\".");
                }
                lines.add(new CartItem(item.getProductid(), product.getProductname(), item.getSelectedweight(),
                        price, item.getQuantity(), item.getImagepath(), 0));
            }
            Cart priced = new Cart(uid, lines, 0, 0);
            priced.recalculate();

            long subtotal = priced.getTotalprice();
            long tax = BigDecimal.valueOf(subtotal).multiply(taxRate).setScale(0, RoundingMode.HALF_UP).longValueExact();
            long total = Math.addExact(subtotal, tax);

            Long remainingCredit = null;
            if (CREDIT_LIMIT.equals(method)) {
                Long current = userSnap.getLong("creditlimit");
                long available = current == null ? 0 : current;
                if (available < total) {
                    throw ApiException.conflict("Insufficient credit limit. Available: ₹" + available + ", required: ₹" + total + ".");
                }
                remainingCredit = available - total;
                tx.update(userRef, "creditlimit", remainingCredit);
            }

            Map<String, Object> order = new LinkedHashMap<>();
            order.put("orderId", orderId);
            order.put("userId", uid);
            order.put("items", lines);
            order.put("subtotal", subtotal);
            order.put("taxAmount", tax);
            order.put("totalAmount", total);
            order.put("status", PLACED);
            order.put("paymentMethod", method);
            order.put("timestamp", Instant.now().toString());
            order.put("shippingAddress", finalAddress);

            tx.create(orderRef, order);
            carts.clearInTransaction(tx, uid);

            Map<String, Object> response = new LinkedHashMap<>(order);
            if (remainingCredit != null) response.put("remainingCreditLimit", remainingCredit);
            return response;
        }).get();
    }

    public List<Map<String, Object>> getAll() throws ExecutionException, InterruptedException {
        return toOrders(db.collection(ORDERS).get().get().getDocuments());
    }

    public List<Map<String, Object>> getForUser(String uid) throws ExecutionException, InterruptedException {
        return toOrders(db.collection(ORDERS).whereEqualTo("userId", uid).get().get().getDocuments());
    }

    /**
     * Moves an order through PLACED -> CONFIRMED -> DELIVERED, or to CANCELLED.
     * Cancelling a credit-limit order returns its amount to the vendor's credit.
     */
    public void updateStatus(String orderId, String requestedStatus) throws ExecutionException, InterruptedException {
        String next = requestedStatus == null ? "" : requestedStatus.trim().toUpperCase();
        if (LEGACY_PENDING.equals(next)) next = PLACED;
        if (!TRANSITIONS.containsKey(next)) throw ApiException.badRequest("Invalid order status: " + requestedStatus);
        final String target = next;

        DocumentReference ref = findOrderRef(orderId);
        db.runTransaction(tx -> {
            DocumentSnapshot snap = tx.get(ref).get();
            if (!snap.exists()) throw ApiException.notFound("Order not found.");
            String current = normalizeStatus(snap.getString("status"));
            if (current.equals(target)) return null;
            Set<String> allowed = TRANSITIONS.getOrDefault(current, Set.of());
            if (!allowed.contains(target)) {
                throw ApiException.conflict("An order that is " + current.toLowerCase() + " cannot be marked " + target.toLowerCase() + ".");
            }

            if (CANCELLED.equals(target) && CREDIT_LIMIT.equalsIgnoreCase(snap.getString("paymentMethod"))) {
                refundCredit(tx, snap);
            }

            Map<String, Object> updates = new HashMap<>();
            updates.put("status", target);
            updates.put("statusUpdatedAt", Instant.now().toString());
            tx.update(ref, updates);
            return null;
        }).get();
    }

    private void refundCredit(Transaction tx, DocumentSnapshot order) throws ExecutionException, InterruptedException {
        String userId = order.getString("userId");
        Long amount = order.getLong("totalAmount");
        if (userId == null || amount == null || amount <= 0) return;
        DocumentReference userRef = db.collection(UserService.USERS).document(userId);
        DocumentSnapshot user = tx.get(userRef).get();
        if (!user.exists()) return;
        Long current = user.getLong("creditlimit");
        tx.update(userRef, "creditlimit", (current == null ? 0 : current) + amount);
    }

    private DocumentReference findOrderRef(String orderId) throws ExecutionException, InterruptedException {
        if (orderId == null || orderId.isBlank() || orderId.contains("/")) throw ApiException.badRequest("Invalid order id.");
        DocumentReference direct = db.collection(ORDERS).document(orderId);
        if (direct.get().get().exists()) return direct;
        // Legacy orders were stored under random document IDs.
        QuerySnapshot q = db.collection(ORDERS).whereEqualTo("orderId", orderId).limit(1).get().get();
        if (q.isEmpty()) throw ApiException.notFound("Order not found.");
        return q.getDocuments().get(0).getReference();
    }

    private static String normalizeStatus(String s) {
        String v = s == null ? PLACED : s.trim().toUpperCase();
        return LEGACY_PENDING.equals(v) ? PLACED : v;
    }

    private static List<Map<String, Object>> toOrders(List<QueryDocumentSnapshot> docs) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (QueryDocumentSnapshot doc : docs) {
            Map<String, Object> m = new LinkedHashMap<>(doc.getData());
            m.putIfAbsent("orderId", doc.getId());
            Object ts = m.get("timestamp");
            if (ts instanceof Timestamp t) m.put("timestamp", t.toDate().toInstant().toString());
            list.add(m);
        }
        // Newest first; ISO timestamps sort lexically, legacy strings fall to the end.
        list.sort(Comparator.comparing((Map<String, Object> m) -> isoOrEmpty(m.get("timestamp"))).reversed());
        return list;
    }

    private static String isoOrEmpty(Object ts) {
        String s = ts == null ? "" : ts.toString();
        return s.matches("^\\d{4}-\\d{2}-\\d{2}T.*") ? s : "";
    }
}
