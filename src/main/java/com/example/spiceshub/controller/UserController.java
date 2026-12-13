package com.example.spiceshub.controller;

import com.example.spiceshub.model.Login;
import com.example.spiceshub.model.User;
import com.example.spiceshub.security.Auth;
import com.example.spiceshub.security.AuthPrincipal;
import com.example.spiceshub.service.UserService;
import com.example.spiceshub.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    /** Public. Returns the profile plus "token". */
    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Login login) throws ExecutionException, InterruptedException {
        if (login == null) throw ApiException.badRequest("Missing credentials.");
        return users.login(login.getPhonenumber(), login.getPassword());
    }

    /** Public self-registration; also used by admins to create vendors. */
    @PostMapping("/register")
    public ResponseEntity<Map<String, String>> register(@RequestBody User user) throws ExecutionException, InterruptedException {
        boolean admin = Auth.current().map(AuthPrincipal::isAdmin).orElse(false);
        String uid = users.register(user, admin);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("message", "Registration received. Your account is pending approval.", "uid", uid));
    }

    @GetMapping("/profile/{uid}")
    public Map<String, Object> getProfile(@PathVariable String uid) throws ExecutionException, InterruptedException {
        Auth.requireSelfOrAdmin(uid);
        return UserService.publicProfile(users.getUser(uid));
    }

    @GetMapping("/all")
    public List<Map<String, Object>> getAllUsers() throws ExecutionException, InterruptedException {
        Auth.requireAdmin();
        return users.getAllUsers().stream().map(UserService::publicProfile).toList();
    }

    /** Partial update. Vendors: own contact details only. Admins: also status and creditlimit. */
    @PutMapping("/update/{uid}")
    public Map<String, String> update(@PathVariable String uid, @RequestBody Map<String, Object> changes)
            throws ExecutionException, InterruptedException {
        AuthPrincipal caller = Auth.requireSelfOrAdmin(uid);
        users.updateUser(uid, changes, caller.isAdmin());
        return Map.of("message", "Profile updated.");
    }

    @DeleteMapping("/delete/{uid}")
    public Map<String, String> delete(@PathVariable String uid) throws ExecutionException, InterruptedException {
        AuthPrincipal caller = Auth.requireAdmin();
        if (caller.uid().equals(uid)) throw ApiException.badRequest("You cannot delete your own account.");
        users.deleteUser(uid);
        return Map.of("message", "User deleted.");
    }

    /** Returns {"status": "APPROVED" | "PENDING" | "REJECTED" | "INACTIVE"}. */
    @GetMapping("/check-status/{uid}")
    public Map<String, String> checkStatus(@PathVariable String uid) throws ExecutionException, InterruptedException {
        Auth.requireSelfOrAdmin(uid);
        return Map.of("status", users.getStatus(uid));
    }
}
