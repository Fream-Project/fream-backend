package org.fream.features.savegamesynchro.entry;

import lombok.Getter;

/**
 * Save entry or path variable of a game or execution plan is invalid
 * Sent to the admin UI as code, subject and detail, the UI has its own texts
 */
@Getter
public class SaveConfigException extends RuntimeException {

    /**
     * What is wrong
     */
    public enum Code {
        ENTRY_NAME_INVALID,
        ENTRY_NAME_DUPLICATE,
        PATH_EMPTY,
        PATH_NOT_ANCHORED,
        PATH_PARENT_SEGMENT,
        UNKNOWN_PLACEHOLDER,
        PLACEHOLDER_NOT_ALLOWED,
        TEXT_OPTION_NOT_ALLOWED,
        SHARE_KEY_REQUIRED,
        SHARE_KEY_INVALID,
        GLOBAL_NOT_ALLOWED,
        VARIABLE_NAME_INVALID,
        VARIABLE_RESERVED,
        VARIABLE_EMPTY,
        VARIABLE_CYCLE
    }

    private final Code code;
    /**
     * Name of the entry or path variable the error is about
     */
    private final String subject;
    /**
     * Further detail, e.g. the placeholder or the cycle, "A -> B -> A".
     */
    private final String detail;

    public SaveConfigException(Code code, String subject, String detail) {
        super(code + " (" + subject + ")" + (detail != null ? ": " + detail : ""));
        this.code = code;
        this.subject = subject;
        this.detail = detail;
    }

    /**
     * Response body for the admin UI
     */
    public java.util.Map<String, Object> toBody() {
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("error", "SAVE_CONFIG_INVALID");
        body.put("code", code.name());
        body.put("subject", subject);
        body.put("detail", detail);
        return body;
    }
}
