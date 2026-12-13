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
 * Errors through a real server, MockMvc does not run the error page: API errors are real status codes with JSON,
 * never a redirect to the admin UI
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ErrorResponsesTest {

    @LocalServerPort
    private int port;

    // Does NOT follow redirects: a 302 must show up as a 302
    private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    /**
     * Helper Method: Request to the real server
     * @param method: String HTTP method
     * @param path: String path
     * @param token: String JWT, null for none
     * @return HttpResponse answer
     */
    private HttpResponse<String> send(String method, String path, String token) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (token != null) b.header("Authorization", "Bearer " + token);
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Helper Method: Answer is an API error with status and JSON
     * @param response: HttpResponse<String> answer
     * @param status: int expected status
     */
    private static void apiError(HttpResponse<String> response, int status) {
        assertEquals(status, response.statusCode(), response.body());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").contains("application/json"), response.headers().map().toString());
        assertTrue(response.body().contains("\"status\":" + status), response.body());
        assertFalse(response.headers().firstValue("Location").isPresent(), "no redirect");
    }

    /**
     * Protected endpoint without login is an error not a redirect
     */
    @Test
    void protectedEndpointWithoutLoginIsAnErrorNotARedirect() throws Exception {
        HttpResponse<String> r = send("GET", "/api/settings/get", null);
        assertTrue(r.statusCode() == 401 || r.statusCode() == 403, r.statusCode() + " " + r.body());
        apiError(r, r.statusCode());
    }

    /**
     * Broken token is an error
     */
    @Test
    void brokenTokenIsAnError() throws Exception {
        HttpResponse<String> r = send("GET", "/api/admin/plugins", "not-a-jwt");
        assertTrue(r.statusCode() == 401 || r.statusCode() == 403, r.statusCode() + " " + r.body());
    }

    /**
     * Unknown API path is 404 JSON
     */
    @Test
    void unknownApiPathIs404Json() throws Exception {
        apiError(send("GET", "/api/does/not/exist", null), 404);
    }

    /**
     * Wrong method is 405
     */
    @Test
    void wrongMethodIs405() throws Exception {
        apiError(send("DELETE", "/api/info", null), 405);
    }

    /**
     * Missing parameter is 400
     */
    @Test
    void missingParameterIs400() throws Exception {
        // lookup needs a code parameter
        HttpResponse<String> r = send("POST", "/api/auth/quick/lookup", null);
        assertTrue(r.statusCode() >= 400 && r.statusCode() < 500, r.statusCode() + " " + r.body());
        assertFalse(r.headers().firstValue("Location").isPresent());
    }

    /**
     * Admin UI routes still go to the single page app
     */
    @Test
    void adminUiRoutesStillGoToTheSinglePageApp() throws Exception {
        HttpResponse<String> r = send("GET", "/gm/some/admin/route", null);
        assertFalse(r.headers().firstValue("Content-Type").orElse("").contains("application/json"),
                "a UI route is no API error: " + r.statusCode());
    }
}
