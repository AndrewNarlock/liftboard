/**
 * Pre-signed uploads and avatar re-encoding (Phase 1; docs/adr/0007). Video comes in Phase 7.
 *
 * <p>Layout inside a feature package: {@code api} (controllers and DTOs), {@code domain}
 * (entities and rules), {@code service} (use cases) and {@code repository} (database access).
 * The rules between these layers are enforced by {@code ArchitectureTest}.
 */
package com.liftboard.media;
