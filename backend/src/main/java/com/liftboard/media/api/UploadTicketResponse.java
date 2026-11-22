package com.liftboard.media.api;

import com.liftboard.media.service.UploadService;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * How to upload one file.
 *
 * @param uploadId send this back once the file is uploaded, for example to set it as the avatar
 * @param url where to send the file. May be relative to the API's base URL (local development)
 * @param method the HTTP method, always {@code PUT}
 * @param headers headers to send exactly as given; they are part of the signature
 * @param expiresAt when the URL stops working
 */
@Schema(name = "UploadTicket")
public record UploadTicketResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID uploadId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String url,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "PUT") String method,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Map<String, String> headers,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant expiresAt) {

    static UploadTicketResponse from(UploadService.UploadTicket ticket) {
        return new UploadTicketResponse(ticket.uploadId(), ticket.upload().url(), ticket.upload().method(),
                ticket.upload().headers(), ticket.upload().expiresAt());
    }
}
