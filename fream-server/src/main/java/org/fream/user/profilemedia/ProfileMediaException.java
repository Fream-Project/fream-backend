package org.fream.user.profilemedia;

/**
 * Rejected upload, code is shown to the client, FILE_TOO_LARGE, UNSUPPORTED_FORMAT, EMPTY_FILE
 */
public class ProfileMediaException extends RuntimeException {

    private final String code;

    public ProfileMediaException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
