import type { ApiError, FieldViolation } from './schema';

/** The machine-readable error codes the backend can return. */
export type ApiErrorCode = ApiError['code'];

/**
 * Why a call failed:
 * - `network`: no response at all (offline, wrong address, server not running)
 * - `timeout`: the server did not answer in time
 * - `api`: the server answered with an error status
 */
export type ApiFailureKind = 'network' | 'timeout' | 'api';

/**
 * The one error type thrown by every API call in the app, so screens can handle failures the
 * same way everywhere.
 */
export class ApiFailure extends Error {
  readonly kind: ApiFailureKind;
  /** HTTP status; only for `api` failures. */
  readonly status?: number;
  /** Backend error code; only when the server sent our error format. */
  readonly code?: ApiErrorCode;
  /** Id to quote when reporting a problem; matches the server logs. */
  readonly requestId?: string;
  /** Rejected fields for `VALIDATION_FAILED`; otherwise empty. */
  readonly fieldErrors: readonly FieldViolation[];

  constructor(
    kind: ApiFailureKind,
    message: string,
    details: {
      status?: number;
      code?: ApiErrorCode;
      requestId?: string;
      fieldErrors?: readonly FieldViolation[];
    } = {},
  ) {
    super(message);
    this.name = 'ApiFailure';
    this.kind = kind;
    this.status = details.status;
    this.code = details.code;
    this.requestId = details.requestId;
    this.fieldErrors = details.fieldErrors ?? [];
  }

  /** True when trying again later could work: no response, a timeout, or a server-side (5xx) error. */
  get isRetryable(): boolean {
    return this.kind !== 'api' || (this.status ?? 0) >= 500 || this.status === 429;
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function isFieldViolation(value: unknown): value is FieldViolation {
  return isRecord(value) && typeof value.field === 'string' && typeof value.message === 'string';
}

/**
 * Converts an error response into an {@link ApiFailure}.
 *
 * The body is treated as untrusted: a proxy or CDN in front of the API can answer with HTML or
 * plain text, so every field is checked before it is used.
 *
 * @param status the HTTP status of the response
 * @param body the parsed response body, whatever it turned out to be
 */
export function toApiFailure(status: number, body: unknown): ApiFailure {
  if (isRecord(body) && typeof body.code === 'string') {
    return new ApiFailure('api', typeof body.detail === 'string' ? body.detail : `Request failed (${status}).`, {
      status,
      code: body.code as ApiErrorCode,
      requestId: typeof body.requestId === 'string' ? body.requestId : undefined,
      fieldErrors: Array.isArray(body.errors) ? body.errors.filter(isFieldViolation) : [],
    });
  }
  return new ApiFailure('api', `Request failed (${status}).`, { status });
}

/**
 * Converts something thrown by `fetch` into an {@link ApiFailure}.
 *
 * @param error whatever was thrown; an aborted request is reported as a timeout
 */
export function fromThrown(error: unknown): ApiFailure {
  if (error instanceof ApiFailure) {
    return error;
  }
  if (isRecord(error) && error.name === 'AbortError') {
    return new ApiFailure('timeout', 'The server took too long to answer.');
  }
  return new ApiFailure('network', 'Could not reach the server.');
}
