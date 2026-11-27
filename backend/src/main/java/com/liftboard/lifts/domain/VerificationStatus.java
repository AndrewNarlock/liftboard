package com.liftboard.lifts.domain;

/**
 * Which board a lift belongs to (docs/PLAN.md section 13.10). Set only by server code: every lift
 * starts unverified, and only an approved video (Phase 7) can make it verified.
 */
public enum VerificationStatus {
    /** No approved video. Shown on the Unverified board with a grey tag. */
    UNVERIFIED,
    /** Its video was approved. Shown on the Verified board with a green check. */
    VERIFIED
}
