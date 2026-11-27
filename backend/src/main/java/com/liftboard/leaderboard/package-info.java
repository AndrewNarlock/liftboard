/**
 * Leaderboards: per-gym boards with filters, the Verified and Unverified tiers, the "Beat this"
 * card, gym records and lifter stats (Phase 3; docs/PLAN.md sections 5.3, 6.2 and 13.10,
 * docs/adr/0010). Rankings come from a {@code LeaderboardStore}; the SQL one is the default.
 *
 * <p>Layout inside a feature package: {@code api} (controllers and DTOs), {@code domain}
 * (entities and rules), {@code service} (use cases) and {@code repository} (database access).
 * The rules between these layers are enforced by {@code ArchitectureTest}.
 */
package com.liftboard.leaderboard;
