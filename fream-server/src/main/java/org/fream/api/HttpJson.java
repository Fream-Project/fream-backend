package org.fream.api;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * GET requests of the built in API providers that answer with JSON
 */
public final class HttpJson {

    static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);

    private HttpJson() {
    }

    /**
     * Loads url and parses the body
     * @param providerName: String provider for the error message
     * @throws APIException on an HTTP status other than 200 or a body that is no JSON
     * @throws IOException / InterruptedException on connection problems
     */
    public static JsonNode get(String providerName, String url, ObjectMapper objectMapper, HttpClient httpClient)
            throws APIException, IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .timeout(REQUEST_TIMEOUT)
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new APIException(providerName, "HTTP Error " + response.statusCode());
        }
        try {
            return objectMapper.readTree(response.body());
        } catch (JacksonException e) {
            throw new APIException(providerName, "Invalid JSON answer: " + e.getOriginalMessage());
        }
    }
}
