package com.liftboard.feed.domain;

/** The feed's tabs (docs/PLAN.md sections 5.5 and 14.1). */
public enum FeedTab {
    /** Posts by people the viewer follows, and the viewer's own. */
    FOLLOWING,
    /** Posts by the viewer's friends (mutual follows), and the viewer's own. */
    FRIENDS,
    /** Posts about gyms within 25 km that the viewer may see. */
    NEARBY;

    /**
     * Returns the cursor kind for this tab, so a cursor from one tab is refused by another.
     *
     * @return a short tag
     */
    public String cursorKind() {
        return switch (this) {
            case FOLLOWING -> "ff";
            case FRIENDS -> "fr";
            case NEARBY -> "fn";
        };
    }
}
