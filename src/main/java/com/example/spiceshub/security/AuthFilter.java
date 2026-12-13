package com.example.spiceshub.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Requires a valid bearer token on every /api request except the public ones.
 * Fine-grained checks (admin only, own data only) are done in {@link Auth}.
 */
public class AuthFilter extends OncePerRequestFilter {

    public static final String PRINCIPAL_ATTRIBUTE = AuthPrincipal.class.getName();

    private final TokenService tokenService;

    public AuthFilter(TokenService tokenService) {
        this.tokenService = tokenService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String header = request.getHeader("Authorization");
        Optional<AuthPrincipal> principal = Optional.empty();
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            principal = tokenService.verify(header.substring(7).trim());
        }
        principal.ifPresent(p -> request.setAttribute(PRINCIPAL_ATTRIBUTE, p));

        if (principal.isEmpty() && !isPublic(request)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Your session has expired. Please log in again.\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean isPublic(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if ("OPTIONS".equals(method)) return true;
        if ("POST".equals(method) && (path.equals("/api/users/login") || path.equals("/api/users/register"))) return true;
        return "GET".equals(method) && path.equals("/api/products/all");
    }
}
