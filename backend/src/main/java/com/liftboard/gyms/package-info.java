/**
 * Gyms: the map, search, nearby gyms, the OpenStreetMap import, and suggestions and reports for
 * moderators (Phase 2; docs/adr/0008 and 0009).
 *
 * <p>Layout inside a feature package: {@code api} (controllers and DTOs), {@code domain}
 * (entities and rules), {@code service} (use cases) and {@code repository} (database access).
 * The rules between these layers are enforced by {@code ArchitectureTest}.
 */
package com.liftboard.gyms;
