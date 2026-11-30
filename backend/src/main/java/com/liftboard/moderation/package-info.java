/**
 * Reports and moderator actions. Built in Phase 5. Blocks were built in Phase 4 and live in
 * {@code users} (docs/adr/0012).
 *
 * <p>Layout inside a feature package: {@code api} (controllers and DTOs), {@code domain}
 * (entities and rules), {@code service} (use cases) and {@code repository} (database access).
 * The rules between these layers are enforced by {@code ArchitectureTest}.
 */
package com.liftboard.moderation;
