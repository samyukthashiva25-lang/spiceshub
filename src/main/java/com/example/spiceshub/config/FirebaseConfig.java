package com.example.spiceshub.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.cloud.FirestoreClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Credentials, in order of preference:
 * 1. FIREBASE_CONFIG_JSON env var holding the service-account JSON (production);
 * 2. GOOGLE_APPLICATION_CREDENTIALS / application default credentials;
 * 3. serviceAccountKey.json on the classpath (local development only, never committed).
 */
@Configuration
public class FirebaseConfig {

    @Bean
    public FirebaseApp firebaseApp() throws IOException {
        if (!FirebaseApp.getApps().isEmpty()) {
            return FirebaseApp.getInstance();
        }
        FirebaseOptions options = FirebaseOptions.builder()
                .setCredentials(loadCredentials())
                .build();
        return FirebaseApp.initializeApp(options);
    }

    @Bean
    public Firestore firestore(FirebaseApp firebaseApp) {
        return FirestoreClient.getFirestore(firebaseApp);
    }

    private static GoogleCredentials loadCredentials() throws IOException {
        String json = System.getenv("FIREBASE_CONFIG_JSON");
        if (json != null && !json.isBlank()) {
            try (InputStream in = new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))) {
                return GoogleCredentials.fromStream(in);
            }
        }
        String gac = System.getenv("GOOGLE_APPLICATION_CREDENTIALS");
        if (gac != null && !gac.isBlank()) {
            return GoogleCredentials.getApplicationDefault();
        }
        ClassPathResource local = new ClassPathResource("serviceAccountKey.json");
        if (local.exists()) {
            try (InputStream in = local.getInputStream()) {
                return GoogleCredentials.fromStream(in);
            }
        }
        throw new IllegalStateException(
                "No Firebase credentials: set FIREBASE_CONFIG_JSON or GOOGLE_APPLICATION_CREDENTIALS.");
    }
}
