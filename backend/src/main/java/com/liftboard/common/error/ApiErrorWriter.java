package com.liftboard.common.error;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes an {@link ApiError} straight to a servlet response.
 *
 * <p>Used where a failure happens before a controller is reached (security filters, rate limits),
 * so those responses have exactly the same shape as errors raised inside controllers.
 */
@Component
public class ApiErrorWriter {

    private final JsonMapper jsonMapper;

    /**
     * Creates the writer.
     *
     * @param jsonMapper the application's JSON mapper, so errors are serialized like any other response
     */
    public ApiErrorWriter(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /**
     * Sends the error as the whole response body.
     *
     * @param response the response to write to; nothing is written if it was already committed
     * @param error the error to send
     * @throws IOException if the client connection fails while writing
     */
    public void write(HttpServletResponse response, ApiError error) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(error.status());
        response.setContentType(ApiError.MEDIA_TYPE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getOutputStream().write(jsonMapper.writeValueAsBytes(error));
    }
}
