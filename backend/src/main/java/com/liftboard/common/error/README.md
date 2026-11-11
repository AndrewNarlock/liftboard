# common/error

The one error format of the API (see `docs/adr/0002-api-error-format.md`).

| Class | Role |
| --- | --- |
| `ErrorCode` | Every error the API can return, with its HTTP status. Clients switch on this |
| `ApiException` | What services throw. Carries an `ErrorCode` and a client-safe message |
| `ApiError`, `FieldViolation` | The response body, sent as `application/problem+json` |
| `GlobalExceptionHandler` | Converts exceptions from controllers into `ApiError` |
| `ApiErrorWriter` | Writes an `ApiError` from a filter, before any controller runs |
| `ApiErrorController` | Replaces Spring Boot's default error page |

To report an error from a service: `throw new ApiException(ErrorCode.CONFLICT, "That username is taken.")`.
The message goes to the client, so it must be safe to show.
