package com.liftboard.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request an id before anything else runs, including security checks.
 *
 * <p>The id is added to the logging context and to the {@code X-Request-Id} response header, so a
 * user can quote it and we can find the matching log lines.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String id = RequestId.resolve(request.getHeader(RequestId.HEADER));
        MDC.put(RequestId.LOG_FIELD, id);
        response.setHeader(RequestId.HEADER, id);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(RequestId.LOG_FIELD);
        }
    }

    /**
     * Keeps the same id when the container re-dispatches a failed request to the error page.
     *
     * @return {@code false}, so error dispatches are filtered too
     */
    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }
}
