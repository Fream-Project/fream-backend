package org.fream.social.messaging;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;

import java.io.IOException;

/**
 * ResourceHttpRequestHandler that allows streaming of resources
 */
@Component
public class StreamingResourceHttpRequestHandler extends ResourceHttpRequestHandler {

    /**
     * Resource resolved before and put into the request
     * @param request: HttpServletRequest
     * @return Resource to stream
     */
    @Override
    protected Resource getResource(HttpServletRequest request) throws IOException {
        // Get custom preresolved resource from request
        Resource resource = (Resource) request.getAttribute(ResourceHttpRequestHandler.class.getName()
                + ".RESOURCE");

        // Return resource if present
        if (resource != null) {
            return resource;
        }

        // Fallback: default resource handling
        return super.getResource(request);
    }
}