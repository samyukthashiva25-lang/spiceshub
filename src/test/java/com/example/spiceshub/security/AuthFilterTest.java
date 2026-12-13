package com.example.spiceshub.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

class AuthFilterTest {

    private final TokenService tokens = new TokenService("0123456789abcdef0123456789abcdef", 1, 1);
    private final AuthFilter filter = new AuthFilter(tokens);

    private MockHttpServletResponse run(MockHttpServletRequest req) throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        return res;
    }

    @Test
    void blocksProtectedEndpointWithoutToken() throws Exception {
        assertEquals(401, run(new MockHttpServletRequest("GET", "/api/users/all")).getStatus());
        assertEquals(401, run(new MockHttpServletRequest("GET", "/api/orders")).getStatus());
        assertEquals(401, run(new MockHttpServletRequest("DELETE", "/api/products/delete/x")).getStatus());
    }

    @Test
    void allowsPublicEndpoints() throws Exception {
        assertEquals(200, run(new MockHttpServletRequest("POST", "/api/users/login")).getStatus());
        assertEquals(200, run(new MockHttpServletRequest("POST", "/api/users/register")).getStatus());
        assertEquals(200, run(new MockHttpServletRequest("GET", "/api/products/all")).getStatus());
        assertEquals(200, run(new MockHttpServletRequest("OPTIONS", "/api/users/all")).getStatus());
    }

    @Test
    void attachesPrincipalForValidToken() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/cart/u1");
        req.addHeader("Authorization", "Bearer " + tokens.issue("u1", "VENDOR"));
        assertEquals(200, run(req).getStatus());
        AuthPrincipal p = (AuthPrincipal) req.getAttribute(AuthFilter.PRINCIPAL_ATTRIBUTE);
        assertEquals("u1", p.uid());
    }

    @Test
    void rejectsInvalidToken() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/cart/u1");
        req.addHeader("Authorization", "Bearer forged.token.value.x");
        assertEquals(401, run(req).getStatus());
    }
}
