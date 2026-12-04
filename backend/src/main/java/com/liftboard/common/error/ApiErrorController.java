package com.liftboard.common.error;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/**
 * Replaces Spring Boot's default error page, so failures that never reach a controller (for
 * example a request the servlet container rejects) still use the {@link ApiError} format.
 */
@RestController
@Hidden
public class ApiErrorController implements ErrorController {

    /**
     * Renders the error the servlet container recorded for this request. The container forwards a
     * failed request here with its original method, so every method is listed on purpose; this only
     * reads request attributes and changes nothing. Caddy hides {@code /error} from the internet.
     *
     * @param request the failed request, carrying the container's error status
     * @return the matching error response, with a generic message
     */
    @RequestMapping(path = "${server.error.path:/error}", method = {RequestMethod.GET, RequestMethod.HEAD,
        RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE, RequestMethod.OPTIONS})
    public ResponseEntity<ApiError> error(HttpServletRequest request) {
        Object recorded = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        int status = recorded instanceof Integer code ? code : 500;
        ApiError error = ApiError.of(ErrorCode.fromHttpStatus(status));
        return ResponseEntity.status(error.status())
                .contentType(MediaType.parseMediaType(ApiError.MEDIA_TYPE))
                .body(error);
    }
}
