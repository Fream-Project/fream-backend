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
     * Helper Method: Login request of the admin panel as a reverse proxy forwards it
     * @param origin: String Origin header of the browser
     * @param forwardedHost: String X-Forwarded-Host of the proxy
     * @return HttpResponse answer
     */
    private HttpResponse<String> loginThroughProxy(String origin, String forwardedHost) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/login"))
                .POST(HttpRequest.BodyPublishers.ofString("{\"username\":\"nobody\",\"password\":\"wrong\"}"))
                .header("Content-Type", "application/json")
                .header("Origin", origin)
                .header("X-Forwarded-Host", forwardedHost)
                .header("X-Forwarded-Proto", "https")
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /**
     * The admin panel behind a reverse proxy is its own origin, a foreign page stays refused
     */
    @Test
    void theAdminPanelBehindAReverseProxyIsItsOwnOrigin() throws Exception {
        assertEquals(401, loginThroughProxy("https://fream.example.org", "fream.example.org").statusCode(),
                "passes CORS, only the login is wrong");
        assertEquals(401, loginThroughProxy("https://fream.example.org:8443", "fream.example.org:8443").statusCode());
        assertEquals(403, loginThroughProxy("https://example.com", "fream.example.org").statusCode());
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
