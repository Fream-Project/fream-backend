package org.fream.api;

/**
 * API Exception Class for API Errors
 */
public class APIException extends Exception {

    /**
     * API Exception with custom Name and ErrorMessage
     * @param apiSystem: String API Name
     * @param customErrorMessage: String Custom Message on Error
     */
    public APIException(String apiSystem, String customErrorMessage) {
        super(String.format("Error while calling %s: %s", apiSystem, customErrorMessage));
    }

    /**
     * API Exception with custom Name
     * @param apiSystem: String API Name
     */
    public APIException(String apiSystem) {
        super(String.format("Error while calling %s", apiSystem));
    }
}
