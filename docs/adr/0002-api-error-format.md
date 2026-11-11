# ADR 0002: One error format for the whole API (RFC 9457 problem details)

- Status: accepted
- Date: 2026-11-11

## Context

`docs/PLAN.md` section 7 requires that "error responses use one format and never include stack
traces or SQL". The mobile app needs to tell error kinds apart reliably (show a field message, ask
the user to log in again, offer a retry), and support needs a way to find the matching server log.
Errors can start in several places: our own code, Bean Validation, Spring MVC, Spring Security's
filters, and the servlet container before any controller runs.

## Decision

Every error response is an `ApiError` sent as `application/problem+json`, following RFC 9457:

```json
{
  "type": "urn:liftboard:problem:validation-failed",
  "title": "Validation failed",
  "status": 400,
  "detail": "One or more fields are invalid.",
  "code": "VALIDATION_FAILED",
  "requestId": "0b9d4c1e-6f1b-4a43-9d9e-2f3f1c7a5b10",
  "errors": [{ "field": "reps", "message": "must be between 1 and 10" }]
}
```

- `code` is a closed enum (`ErrorCode`). Clients switch on it, never on text.
- `requestId` is also the `X-Request-Id` response header and is on every log line of that request.
- Services throw `ApiException(ErrorCode, safeMessage)`. They never touch HTTP types.
- 4xx responses carry a helpful, safe message. 5xx responses are logged in full on the server and
  answered with a generic message.
- All sources are covered: `GlobalExceptionHandler` (controllers), the entry point and access-denied
  handler in `SecurityConfig` (security filters), and `ApiErrorController` (the container).
- `type` is a URN, not a URL, because the product's domain is not chosen yet.

## Alternatives considered

- Spring's built-in `ProblemDetail`: close, but its extension fields are an untyped map, so the
  OpenAPI contract and the generated TypeScript types could not describe `code` and `errors`.
- A custom envelope (`{ "error": { ... } }`): works, but is one more format to learn when a standard
  exists.
- HTTP status alone: cannot separate, say, "email not verified" from "blocked", both 403.

## Consequences

- Adding an `ErrorCode` is a compatible change; removing or renaming one is a breaking change.
- `ErrorFormatTest` and `ApplicationIT` fail if any path produces another format or leaks internals.
- Unknown JSON fields are rejected (`MALFORMED_REQUEST`), so old clients that send a field the
  server has dropped get a clear error instead of being silently ignored. Keep that in mind when
  removing request fields.
