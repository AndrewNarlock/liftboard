package com.liftboard.moderation.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A target with open reports, as the moderation queue lists it.
 *
 * @param type what kind of target
 * @param targetId the target
 * @param targetUserId whose content it is
 * @param targetUsername their username
 * @param reports open reports
 * @param reporters different people who reported it
 * @param firstReportedAt the oldest open report
 * @param lastReportedAt the newest open report
 * @param reasons the reasons given
 */
public record OpenCase(ReportTargetType type, UUID targetId, UUID targetUserId, String targetUsername,
        int reports, int reporters, Instant firstReportedAt, Instant lastReportedAt, List<ReportReason> reasons) {
}
