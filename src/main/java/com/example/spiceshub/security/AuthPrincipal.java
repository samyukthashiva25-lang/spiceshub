package com.example.spiceshub.security;

/** The caller identified by a verified API token. */
public record AuthPrincipal(String uid, String role) {

    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_VENDOR = "VENDOR";

    public boolean isAdmin() {
        return ROLE_ADMIN.equals(role);
    }
}
