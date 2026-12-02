package com.liftboard.moderation.domain;

/**
 * The moderation rules the user chose at the start of Phase 5 (docs/adr/0015), as plain code.
 */
public final class ModerationRules {

    /** Reports from this many different people hide a post or comment until a moderator looks. */
    public static final int AUTO_HIDE_REPORTERS = 3;
    /** The response time the App Store expects for reports. Shown on the admin page. */
    public static final long RESPONSE_TARGET_HOURS = 24;
    /** Longest note a reporter can add. */
    public static final int MAX_REPORT_DETAILS = 500;

    private ModerationRules() {
    }

    /**
     * Decides whether a target should be hidden automatically now.
     *
     * @param type what was reported
     * @param distinctOpenReporters how many different people have open reports on it
     * @param moderatorKeptIt whether a moderator already looked and kept it; their decision is final
     * @return {@code true} if it should be hidden until a moderator looks
     */
    public static boolean shouldAutoHide(ReportTargetType type, int distinctOpenReporters, boolean moderatorKeptIt) {
        return type.hiddenByReports() && !moderatorKeptIt && distinctOpenReporters >= AUTO_HIDE_REPORTERS;
    }
}
