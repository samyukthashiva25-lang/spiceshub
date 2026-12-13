package com.example.spiceshub;

import com.google.cloud.firestore.Firestore;
import com.google.firebase.FirebaseApp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Boots the full app (Firebase mocked) and checks that protected endpoints require a token. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.auth.token-secret=test-secret-test-secret-test-secret")
class SpiceshubApplicationTests {

    @MockitoBean
    FirebaseApp firebaseApp;

    @MockitoBean
    Firestore firestore;

    @LocalServerPort
    int port;

    @Autowired
    org.springframework.context.ApplicationContext context;

    private HttpResponse<String> send(String method, String path, String origin) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (origin != null) b.header("Origin", origin);
        return HttpClient.newHttpClient().send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void contextLoads() {
        assertTrue(context.containsBean("userService"));
    }

    @Test
    void protectedEndpointsReturn401WithCorsHeaders() throws Exception {
        HttpResponse<String> res = send("GET", "/api/users/all", "https://spicehubadmin.netlify.app");
        assertEquals(401, res.statusCode());
        assertEquals("https://spicehubadmin.netlify.app",
                res.headers().firstValue("Access-Control-Allow-Origin").orElse(null));
        assertTrue(res.body().contains("\"error\""));

        assertEquals(401, send("GET", "/api/orders", null).statusCode());
        assertEquals(401, send("POST", "/api/orders/checkout/someone", null).statusCode());
        assertEquals(401, send("PUT", "/api/users/update/someone", null).statusCode());
    }

    @Test
    void unknownOriginIsRejected() throws Exception {
        assertEquals(403, send("GET", "/api/products/all", "https://evil.example").statusCode());
    }
}
