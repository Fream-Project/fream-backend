package org.fream.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CORS through a real server: only the origins of app.cors.allowed-origins get an allow header, never with credentials
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class CorsTest {

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newHttpClient();

    /**
     * Helper Method: CORS preflight from an origin
     * @param origin: String Origin header
     * @return HttpResponse answer
     */
    private HttpResponse<String> preflight(String origin) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/settings/get"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "authorization")
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Client webview and dev servers are allowed
     */
    @Test
    void clientWebviewAndDevServersAreAllowed() throws Exception {
        for (String origin : new String[]{"tauri://localhost", "http://tauri.localhost", "https://tauri.localhost",
                "http://localhost:1420", "http://localhost:5173"}) {
            HttpResponse<String> r = preflight(origin);
            assertEquals(200, r.statusCode(), origin);
            assertEquals(origin, r.headers().firstValue("Access-Control-Allow-Origin").orElse(null), origin);
            assertFalse(r.headers().firstValue("Access-Control-Allow-Credentials").isPresent(), origin);
        }
    }

    /**
     * Foreign websites are refused
     */
    @Test
    void foreignWebsitesAreRefused() throws Exception {
        for (String origin : new String[]{"https://example.com", "http://localhost:8081", "null"}) {
            HttpResponse<String> r = preflight(origin);
            assertEquals(403, r.statusCode(), origin);
            assertFalse(r.headers().firstValue("Access-Control-Allow-Origin").isPresent(), origin);
        }
    }
}
