package com.liftboard.moderation.domain;

/** Why someone reported something. Stored by name. */
public enum ReportReason {
    /** Ads, scams or repeated junk. */
    SPAM,
    /** Bullying or harassment. */
    HARASSMENT,
    /** Hate speech or slurs. */
    HATE,
    /** Nudity or sexual content. */
    SEXUAL,
    /** Violence or threats. */
    VIOLENCE,
    /** Self-harm or suicide. */
    SELF_HARM,
    /** A lift that looks fake or impossible. */
    FAKE_LIFT,
    /** Pretending to be someone else. */
    IMPERSONATION,
    /** Something else; the details say what. */
    OTHER
}
