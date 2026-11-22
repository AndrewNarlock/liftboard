/**
 * Sign-up, login, sessions, password reset and Apple and Google sign-in (Phase 1).
 * Design: docs/adr/0006; controls: docs/security.md.
 *
 * <p>Layout inside a feature package: {@code api} (controllers and DTOs), {@code domain}
 * (entities and rules), {@code service} (use cases) and {@code repository} (database access).
 * The rules between these layers are enforced by {@code ArchitectureTest}.
 */
package com.liftboard.auth;
