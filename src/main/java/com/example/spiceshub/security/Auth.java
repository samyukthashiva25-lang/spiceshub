package com.example.spiceshub.security;

import com.example.spiceshub.web.ApiException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.Optional;

/** Authorization helpers for controllers. */
public final class Auth {

    private Auth() {
    }

    public static Optional<AuthPrincipal> current() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs == null) return Optional.empty();
        Object value = attrs.getAttribute(AuthFilter.PRINCIPAL_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        return value instanceof AuthPrincipal p ? Optional.of(p) : Optional.empty();
    }

    public static AuthPrincipal require() {
        return current().orElseThrow(() -> ApiException.unauthorized("Please log in."));
    }

    public static AuthPrincipal requireAdmin() {
        AuthPrincipal p = require();
        if (!p.isAdmin()) throw ApiException.forbidden("Administrator access required.");
        return p;
    }

    /** The caller must be the owner of {@code uid} or an admin. */
    public static AuthPrincipal requireSelfOrAdmin(String uid) {
        AuthPrincipal p = require();
        if (!p.isAdmin() && !p.uid().equals(uid)) throw ApiException.forbidden("You can only access your own account.");
        return p;
    }

    /** The caller must be the owner of {@code uid} (admins included only for their own account). */
    public static AuthPrincipal requireSelf(String uid) {
        AuthPrincipal p = require();
        if (!p.uid().equals(uid)) throw ApiException.forbidden("You can only access your own account.");
        return p;
    }
}
