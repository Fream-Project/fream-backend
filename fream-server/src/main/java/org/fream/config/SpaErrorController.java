package org.fream.config;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Errors, API requests get the real status with a small JSON body
 * Before every error but 404 redirected to / and clients saw the admin index.html with 200 instead of the error
 * Everything else is the admin UI, unknown paths are its routes, other errors go to its start page
 */
@Controller
public class SpaErrorController implements ErrorController {

    /**
     * Answers an error by path
     * @param request: HttpServletRequest with the error attributes
     * @return Object JSON body for the API, else index.html or a redirect
     */
    @RequestMapping("/error")
    public Object handleError(HttpServletRequest request) {
        int status = statusOf(request);
        Object uri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        String path = uri == null ? "" : uri.toString();

        if (path.startsWith("/api/") || path.equals("/api")) {
            HttpStatus resolved = HttpStatus.resolve(status);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("status", status);
            body.put("error", resolved != null ? resolved.getReasonPhrase() : "Error");
            body.put("path", path);
            return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
        }
        if (status == 404) {
            return "forward:/index.html";
        }
        return "redirect:/";
    }

    /**
     * Helper Method: Status code of the error
     * @param request: HttpServletRequest with the error attributes
     * @return int status, 500 when unknown
     */
    private static int statusOf(HttpServletRequest request) {
        Object status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        try {
            return status == null ? 500 : Integer.parseInt(status.toString());
        } catch (NumberFormatException e) {
            return 500;
        }
    }
}
