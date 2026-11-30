/**
 * Posts, likes, comments, the feed tabs and follow suggestions (docs/PLAN.md section 5.5). Follows,
 * friends and blocks live in {@code users} (docs/adr/0012); the feed reads them through its queries.
 *
 * <p>Layout inside a feature package: {@code api} (controllers and DTOs), {@code domain}
 * (entities and rules), {@code service} (use cases) and {@code repository} (database access).
 * The rules between these layers are enforced by {@code ArchitectureTest}.
 */
package com.liftboard.feed;
