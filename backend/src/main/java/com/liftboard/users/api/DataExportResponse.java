package com.liftboard.users.api;

import com.liftboard.users.service.DataExportService.DataExport;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Everything LiftBoard stores about the caller.
 *
 * @param generatedAt when the export was made
 * @param profile the profile, including private fields
 * @param bodyWeight every body-weight measurement, newest first
 * @param other one section per feature that stores personal data, for example {@code signIn}
 */
@Schema(name = "DataExport")
public record DataExportResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant generatedAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) MyProfileResponse profile,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<BodyWeightResponse> bodyWeight,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Map<String, Object> other) {

    static DataExportResponse from(DataExport export) {
        return new DataExportResponse(export.generatedAt(), MyProfileResponse.from(export.profile()),
                export.bodyWeight().stream().map(BodyWeightResponse::from).toList(), export.other());
    }
}
