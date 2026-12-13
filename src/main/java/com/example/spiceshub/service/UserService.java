package com.example.spiceshub.service;

import com.example.spiceshub.model.User;
import com.example.spiceshub.security.AuthPrincipal;
import com.example.spiceshub.security.LoginAttemptLimiter;
import com.example.spiceshub.security.TokenService;
import com.example.spiceshub.web.ApiException;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;

@Service
public class UserService {

    static final String USERS = "users";
    private static final Set<String> STATUSES = Set.of(
            User.STATUS_PENDING, User.STATUS_APPROVED, User.STATUS_REJECTED, User.STATUS_INACTIVE);
    private static final String INVALID_LOGIN = "Invalid phone number or password.";

    private final Firestore db;
    private final TokenService tokens;
    private final LoginAttemptLimiter limiter;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public UserService(Firestore db, TokenService tokens, LoginAttemptLimiter limiter) {
        this.db = db;
        this.tokens = tokens;
        this.limiter = limiter;
    }

    // ---------- Authentication ----------

    /** Returns the user's public profile plus a signed "token". */
    public Map<String, Object> login(String rawPhone, String password) throws ExecutionException, InterruptedException {
        if (rawPhone == null || password == null || password.isEmpty()) throw ApiException.unauthorized(INVALID_LOGIN);
        String phone;
        try {
            phone = Validation.phone(rawPhone);
        } catch (ApiException e) {
            throw ApiException.unauthorized(INVALID_LOGIN);
        }
        if (limiter.isBlocked(phone)) {
            throw ApiException.tooManyRequests("Too many failed attempts. Try again in 15 minutes.");
        }

        DocumentSnapshot doc = findByPhone(phone);
        User user = doc == null ? null : toUser(doc);
        if (user == null || !passwordMatches(user, password)) {
            limiter.recordFailure(phone);
            throw ApiException.unauthorized(INVALID_LOGIN);
        }
        limiter.recordSuccess(phone);

        // Transparently upgrade legacy plain-text passwords to BCrypt.
        if (!isBcrypt(user.getPassword())) {
            doc.getReference().update("password", encoder.encode(password)).get();
        }

        String role = AuthPrincipal.ROLE_ADMIN.equalsIgnoreCase(user.getRole()) ? AuthPrincipal.ROLE_ADMIN : AuthPrincipal.ROLE_VENDOR;
        Map<String, Object> body = publicProfile(user);
        body.put("role", role);
        body.put("token", tokens.issue(user.getUid(), role));
        return body;
    }

    private boolean passwordMatches(User user, String password) {
        String stored = user.getPassword();
        if (stored == null || stored.isEmpty()) return false;
        if (isBcrypt(stored)) return encoder.matches(password, stored);
        return MessageDigest.isEqual(stored.getBytes(StandardCharsets.UTF_8), password.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isBcrypt(String s) {
        return s != null && s.length() == 60 && (s.startsWith("$2a$") || s.startsWith("$2b$") || s.startsWith("$2y$"));
    }

    // ---------- Registration ----------

    /** Creates a PENDING vendor. Only an admin caller may set an initial credit limit. */
    public String register(User input, boolean callerIsAdmin) throws ExecutionException, InterruptedException {
        if (input == null) throw ApiException.badRequest("Missing registration details.");

        User user = new User();
        user.setShopname(Validation.required(input.getShopname(), "Shop name", 120));
        user.setOwnername(Validation.required(input.getOwnername(), "Owner name", 120));
        user.setPhonenumber(Validation.phone(input.getPhonenumber()));
        user.setEmailid(Validation.email(input.getEmailid()));
        user.setGstnumber(Validation.gst(input.getGstnumber()));
        user.setImage(Validation.optional(input.getImage(), "Image", 700_000));
        Validation.password(input.getPassword());
        user.setPassword(encoder.encode(input.getPassword()));
        user.setRole(AuthPrincipal.ROLE_VENDOR);
        user.setStatus(User.STATUS_PENDING);
        user.setCreditlimit(callerIsAdmin ? Math.max(0, input.getCreditlimit()) : 0);

        DocumentReference ref = db.collection(USERS).document(); // always server-generated
        String phone = user.getPhonenumber();

        db.runTransaction(tx -> {
            if (!tx.get(db.collection(USERS).whereEqualTo("phonenumber", phone).limit(1)).get().isEmpty()) {
                throw ApiException.conflict("An account with this phone number already exists.");
            }
            tx.create(ref, toDocument(user));
            return null;
        }).get();
        return ref.getId();
    }

    // ---------- Reads ----------

    public User getUser(String uid) throws ExecutionException, InterruptedException {
        DocumentSnapshot doc = db.collection(USERS).document(uid).get().get();
        if (!doc.exists()) throw ApiException.notFound("User not found.");
        return toUser(doc);
    }

    public List<User> getAllUsers() throws ExecutionException, InterruptedException {
        List<User> users = new ArrayList<>();
        for (QueryDocumentSnapshot doc : db.collection(USERS).get().get().getDocuments()) {
            User u = toUser(doc);
            if (u != null) users.add(u);
        }
        return users;
    }

    public String getStatus(String uid) throws ExecutionException, InterruptedException {
        String status = getUser(uid).getStatus();
        return status == null ? User.STATUS_PENDING : status.toUpperCase();
    }

    /** Throws 403 unless the user is APPROVED (used before cart and checkout operations). */
    public void requireApproved(String uid) throws ExecutionException, InterruptedException {
        String status = getStatus(uid);
        if (!User.STATUS_APPROVED.equals(status)) {
            throw ApiException.forbidden("Your account is " + status.toLowerCase() + ". Ordering is not available.");
        }
    }

    // ---------- Updates ----------

    /**
     * Partial update: only non-null fields in {@code changes} are written.
     * Vendors may edit their own contact details; admins may also set status and credit limit.
     */
    public void updateUser(String uid, Map<String, Object> changes, boolean callerIsAdmin)
            throws ExecutionException, InterruptedException {
        if (changes == null || changes.isEmpty()) throw ApiException.badRequest("Nothing to update.");

        Map<String, Object> updates = new HashMap<>();
        if (changes.get("shopname") != null) updates.put("shopname", Validation.required(str(changes.get("shopname")), "Shop name", 120));
        if (changes.get("ownername") != null) updates.put("ownername", Validation.required(str(changes.get("ownername")), "Owner name", 120));
        if (changes.containsKey("emailid")) updates.put("emailid", Validation.email(str(changes.get("emailid"))));
        if (changes.containsKey("gstnumber")) updates.put("gstnumber", Validation.gst(str(changes.get("gstnumber"))));
        if (changes.containsKey("image")) updates.put("image", Validation.optional(str(changes.get("image")), "Image", 700_000));

        if (callerIsAdmin) {
            if (changes.get("status") != null) {
                String status = str(changes.get("status")).trim().toUpperCase();
                if (!STATUSES.contains(status)) throw ApiException.badRequest("Invalid status: " + status);
                updates.put("status", status);
            }
            if (changes.get("creditlimit") != null) {
                Long limit = toLong(changes.get("creditlimit"));
                if (limit == null || limit < 0) throw ApiException.badRequest("Credit limit must be zero or more.");
                updates.put("creditlimit", limit);
            }
        }
        if (updates.isEmpty()) throw ApiException.badRequest("Nothing to update.");

        DocumentReference ref = db.collection(USERS).document(uid);
        if (!ref.get().get().exists()) throw ApiException.notFound("User not found.");
        ref.update(updates).get();
    }

    public void deleteUser(String uid) throws ExecutionException, InterruptedException {
        DocumentReference ref = db.collection(USERS).document(uid);
        if (!ref.get().get().exists()) throw ApiException.notFound("User not found.");
        ref.delete().get();
        db.collection(CartService.CARTS).document(uid).delete().get();
    }

    // ---------- Mapping ----------

    /** Profile fields safe to return to clients (never the password). */
    public static Map<String, Object> publicProfile(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("uid", u.getUid());
        m.put("shopname", u.getShopname());
        m.put("ownername", u.getOwnername());
        m.put("phonenumber", u.getPhonenumber());
        m.put("emailid", u.getEmailid());
        m.put("gstnumber", u.getGstnumber());
        m.put("image", u.getImage());
        m.put("creditlimit", u.getCreditlimit());
        m.put("status", u.getStatus() == null ? User.STATUS_PENDING : u.getStatus());
        m.put("role", u.getRole() == null ? AuthPrincipal.ROLE_VENDOR : u.getRole());
        return m;
    }

    private DocumentSnapshot findByPhone(String phone) throws ExecutionException, InterruptedException {
        QuerySnapshot q = db.collection(USERS).whereEqualTo("phonenumber", phone).limit(1).get().get();
        return q.isEmpty() ? null : q.getDocuments().get(0);
    }

    private static User toUser(DocumentSnapshot doc) {
        User u = doc.toObject(User.class);
        if (u != null && (u.getUid() == null || u.getUid().isBlank())) u.setUid(doc.getId());
        return u;
    }

    private static Map<String, Object> toDocument(User u) {
        Map<String, Object> m = publicProfile(u);
        m.remove("uid");
        m.put("password", u.getPassword());
        return m;
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private static Long toLong(Object o) {
        if (o instanceof Number n) return n.longValue();
        try {
            return o == null ? null : Long.parseLong(o.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
