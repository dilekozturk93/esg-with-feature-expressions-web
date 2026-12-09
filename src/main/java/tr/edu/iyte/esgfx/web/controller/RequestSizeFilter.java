package tr.edu.iyte.esgfx.web.controller;

import java.io.IOException;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Refuses a request to the API whose body is larger than any the page sends,
 * before the body is read.
 *
 * <p>The limit of one megabyte for a model file is checked on the file itself,
 * which is after the whole body has been parsed; this is the bound on the body.
 * It has room for two model files at their limit as JSON strings, in which
 * quotes and line breaks take two characters, and for the feature selections
 * of the largest list of products.
 */
@Component
class RequestSizeFilter extends OncePerRequestFilter {

    static final long MAX_BODY_BYTES = 8L * 1024 * 1024;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + "/api/")
                || !"POST".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long length = request.getContentLengthLong();
        if (length < 0) {
            refuse(response, HttpStatus.LENGTH_REQUIRED, "The request must state the length of its body.");
        } else if (length > MAX_BODY_BYTES) {
            refuse(response, HttpStatus.PAYLOAD_TOO_LARGE, "The request is larger than the "
                    + (MAX_BODY_BYTES / (1024 * 1024)) + " MB a request may be.");
        } else {
            chain.doFilter(request, response);
        }
    }

    private static void refuse(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
