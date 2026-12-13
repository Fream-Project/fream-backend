package org.fream.api;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of HttpJson
 */
class HttpJsonTest {

    private HttpServer server;
    private String base;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();

    /**
     * Setup before each test
     */
    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        answer("/ok", 200, "{\"items\":[{\"id\":1,\"name\":\"Stray\"}]}");
        answer("/missing", 404, "{\"error\":\"nope\"}");
        answer("/broken", 200, "<html>not json");
        answer("/empty", 200, "");
        answer("/redirect", 302, "");
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /**
     * Helper Method: Local server answers a path with status and body
     * @param path: String to answer
     * @param status: int HTTP status
     * @param body: String answer body
     */
    private void answer(String path, int status, String body) {
        server.createContext(path, exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
    }

    /**
     * Cleanup after each test
     */
    @AfterEach
    void stop() {
        server.stop(0);
    }

    /**
     * Parses JSON
     */
    @Test
    void parsesJson() throws Exception {
        JsonNode root = HttpJson.get("TEST", base + "/ok", mapper, client);
        assertEquals("Stray", root.path("items").get(0).path("name").asText());
    }

    /**
     * Other status is an API error with the status and provider
     */
    @Test
    void otherStatusIsAnApiErrorWithTheStatusAndProvider() {
        APIException e = assertThrows(APIException.class, () -> HttpJson.get("TEST", base + "/missing", mapper, client));
        assertTrue(e.getMessage().contains("404"), e.getMessage());
        assertTrue(e.getMessage().contains("TEST"), e.getMessage());
        assertThrows(APIException.class, () -> HttpJson.get("TEST", base + "/redirect", mapper, client));
    }

    /**
     * Body that is no JSON is an API error
     */
    @Test
    void bodyThatIsNoJsonIsAnApiError() {
        APIException e = assertThrows(APIException.class, () -> HttpJson.get("TEST", base + "/broken", mapper, client));
        assertTrue(e.getMessage().contains("Invalid JSON"), e.getMessage());
    }

    /**
     * Empty body gives a missing node not an exception
     */
    @Test
    void emptyBodyGivesAMissingNodeNotAnException() throws Exception {
        assertTrue(HttpJson.get("TEST", base + "/empty", mapper, client).isMissingNode());
    }

    /**
     * Unreachable server is a connection error
     */
    @Test
    void unreachableServerIsAConnectionError() throws IOException {
        int freePort;
        try (ServerSocket socket = new ServerSocket(0)) {
            freePort = socket.getLocalPort();
        }
        assertThrows(IOException.class, () -> HttpJson.get("TEST", "http://127.0.0.1:" + freePort + "/", mapper, client));
    }

    /**
     * Invalid URL is refused
     */
    @Test
    void invalidUrlIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> HttpJson.get("TEST", "not a url", mapper, client));
    }
}
