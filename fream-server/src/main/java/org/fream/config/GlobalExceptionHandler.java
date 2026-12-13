package org.fream.config;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Map;

/**
 * Global Exception Handling
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Handler for maximum Upload Size Exception
     * @param exc: MaxUploadSizeExceededException
     * @return ResponseEntity with Error and Error-Message
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<?> handleMaxSizeException(MaxUploadSizeExceededException exc) {
        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE)
                .body(Map.of(
                        "error", "FILE_TOO_LARGE",
                        "message", "The uploaded file exceeds the maximum allowed size of "
                                + exc.getMaxUploadSize() / (1024 * 1024) + " MB."
                ));
    }

    /**
     * Something the user may not do, rights, roles, locked account or registration disabled
     * @param e: PermissionException thrown
     * @return ResponseEntity 403 with error and permission
     */
    @ExceptionHandler(org.fream.permission.PermissionException.class)
    public ResponseEntity<?> handlePermission(org.fream.permission.PermissionException e) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("status", 403);
        body.put("error", e.getCode());
        body.put("message", e.getMessage());
        if (e.getPermission() != null) body.put("permission", e.getPermission());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }
}
