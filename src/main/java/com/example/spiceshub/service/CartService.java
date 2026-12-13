package com.example.spiceshub.service;

import com.example.spiceshub.model.Cart;
import com.example.spiceshub.model.CartItem;
import com.example.spiceshub.model.Product;
import com.example.spiceshub.web.ApiException;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Transaction;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

@Service
public class CartService {

    static final String CARTS = "carts";
    static final long MAX_QUANTITY = 10_000;

    private final Firestore db;
    private final ProductService products;
    private final UserService users;

    public CartService(Firestore db, ProductService products, UserService users) {
        this.db = db;
        this.products = products;
        this.users = users;
    }

    DocumentReference ref(String uid) {
        return db.collection(CARTS).document(uid);
    }

    public Cart getCart(String uid) throws ExecutionException, InterruptedException {
        DocumentSnapshot doc = ref(uid).get().get();
        return doc.exists() ? read(doc, uid) : Cart.empty(uid);
    }

    static Cart read(DocumentSnapshot doc, String uid) {
        Cart cart = doc.exists() ? doc.toObject(Cart.class) : null;
        if (cart == null) cart = Cart.empty(uid);
        if (cart.getItems() == null) cart.setItems(new ArrayList<>());
        cart.setUid(uid);
        return cart;
    }

    /** Adds a variant; the unit price always comes from the product, never from the client. */
    public Cart addItem(String uid, String productId, String weight, long quantity)
            throws ExecutionException, InterruptedException {
        if (productId == null || productId.isBlank()) throw ApiException.badRequest("Missing product.");
        if (weight == null || weight.isBlank()) throw ApiException.badRequest("Select a pack size.");
        checkQuantity(quantity);
        users.requireApproved(uid);

        return db.runTransaction(tx -> {
            Product product = ProductService.fromSnapshot(tx.get(products.ref(productId)).get());
            if (product == null || !product.isIspublished()) throw ApiException.notFound("This product is no longer available.");
            Long price = ProductService.priceFor(product, weight);
            if (price == null) throw ApiException.badRequest("This pack size is no longer available.");

            Cart cart = read(tx.get(ref(uid)).get(), uid);
            CartItem line = find(cart, productId, weight);
            if (line == null) {
                line = new CartItem(productId, product.getProductname(), weight.trim(), price, 0, imageUrl(product), 0);
                cart.getItems().add(line);
            }
            long newQty = line.getQuantity() + quantity;
            checkQuantity(newQty);
            line.setQuantity(newQty);
            line.setPriceperunit(price);
            line.setProductname(product.getProductname());
            cart.recalculate();
            tx.set(ref(uid), cart);
            return cart;
        }).get();
    }

    /** Sets a line's quantity; zero or less removes it. */
    public Cart setQuantity(String uid, String productId, String weight, long quantity)
            throws ExecutionException, InterruptedException {
        if (productId == null || productId.isBlank()) throw ApiException.badRequest("Missing product.");
        if (quantity > 0) {
            checkQuantity(quantity);
            users.requireApproved(uid);
        }

        return db.runTransaction(tx -> {
            Cart cart = read(tx.get(ref(uid)).get(), uid);
            if (quantity <= 0) {
                cart.getItems().removeIf(i -> matches(i, productId, weight));
            } else {
                CartItem line = find(cart, productId, weight);
                if (line == null) throw ApiException.notFound("Item is not in your cart.");
                line.setQuantity(quantity);
            }
            cart.recalculate();
            tx.set(ref(uid), cart);
            return cart;
        }).get();
    }

    public Cart clear(String uid) throws ExecutionException, InterruptedException {
        Cart cart = Cart.empty(uid);
        ref(uid).set(cart).get();
        return cart;
    }

    void clearInTransaction(Transaction tx, String uid) {
        tx.set(ref(uid), Cart.empty(uid));
    }

    private static CartItem find(Cart cart, String productId, String weight) {
        return cart.getItems().stream().filter(i -> matches(i, productId, weight)).findFirst().orElse(null);
    }

    private static boolean matches(CartItem i, String productId, String weight) {
        return Objects.equals(i.getProductid(), productId)
                && (weight == null || (i.getSelectedweight() != null && i.getSelectedweight().trim().equalsIgnoreCase(weight.trim())));
    }

    private static void checkQuantity(long q) {
        if (q < 1 || q > MAX_QUANTITY) throw ApiException.badRequest("Quantity must be between 1 and " + MAX_QUANTITY + ".");
    }

    /** Only store real URLs: inline data: images would bloat every cart and order document. */
    private static String imageUrl(Product p) {
        String img = p.getImages();
        return img != null && (img.startsWith("https://") || img.startsWith("http://")) ? img : null;
    }
}
