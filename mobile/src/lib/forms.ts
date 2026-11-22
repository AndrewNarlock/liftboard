import { ApiFailure } from '@/api/errors';

/**
 * Form rules that mirror the server's, so most mistakes are caught before a request is sent.
 * The server always checks again; these only give faster feedback.
 */

/** Field name to message, for showing errors under each field. */
export type FieldErrors = Readonly<Record<string, string>>;

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const USERNAME = /^[A-Za-z0-9_]{3,20}$/;
const ISO_DATE = /^(\d{4})-(\d{2})-(\d{2})$/;

/** Checks an email address. */
export function emailProblem(email: string): string | undefined {
  return EMAIL.test(email.trim()) ? undefined : 'Enter a valid email address.';
}

/** Checks a new password: 10 to 128 characters. Common passwords are refused by the server. */
export function passwordProblem(password: string): string | undefined {
  const length = [...password].length;
  if (length < 10) {
    return 'Use at least 10 characters. A short phrase works well.';
  }
  return length > 128 ? 'Use at most 128 characters.' : undefined;
}

/** Checks a username's format. Availability is checked by the server. */
export function usernameProblem(username: string): string | undefined {
  return USERNAME.test(username) ? undefined : 'Use 3 to 20 letters, numbers or underscores.';
}

/**
 * Checks a birth date: a real date, in the past, and at least 18 years ago.
 *
 * @param iso the date as `YYYY-MM-DD`
 * @param today today's date; tests pass their own
 */
export function birthDateProblem(iso: string, today: Date = new Date()): string | undefined {
  const match = ISO_DATE.exec(iso);
  if (!match) {
    return 'Enter your full date of birth.';
  }
  const [year, month, day] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const date = new Date(Date.UTC(year, month - 1, day));
  if (date.getUTCFullYear() !== year || date.getUTCMonth() !== month - 1 || date.getUTCDate() !== day) {
    return 'That date does not exist.';
  }
  const eighteenth = new Date(Date.UTC(year + 18, month - 1, day));
  const todayUtc = Date.UTC(today.getUTCFullYear(), today.getUTCMonth(), today.getUTCDate());
  if (eighteenth.getTime() > todayUtc) {
    return 'You must be at least 18 to use LiftBoard.';
  }
  return year < today.getUTCFullYear() - 120 ? 'Enter a valid date of birth.' : undefined;
}

/** Drops fields that have no problem. */
export function compactErrors(errors: Record<string, string | undefined>): FieldErrors {
  return Object.fromEntries(Object.entries(errors).filter((entry): entry is [string, string] => Boolean(entry[1])));
}

/**
 * Turns the server's per-field errors into messages for the form, with the first letter capitalized.
 *
 * @param error whatever a submit threw
 */
export function serverFieldErrors(error: unknown): FieldErrors {
  if (!(error instanceof ApiFailure)) {
    return {};
  }
  const errors: Record<string, string> = {};
  for (const violation of error.fieldErrors) {
    const text = violation.message.charAt(0).toUpperCase() + violation.message.slice(1);
    errors[violation.field] = text.endsWith('.') ? text : `${text}.`;
  }
  return errors;
}

/**
 * The message to show for a failed submit that is not about one field.
 *
 * @param error whatever a submit threw
 * @returns a friendly sentence; never raw technical details
 */
export function submitMessage(error: unknown): string {
  if (!(error instanceof ApiFailure)) {
    return 'Something went wrong. Please try again.';
  }
  switch (error.kind) {
    case 'network':
      return "Can't reach LiftBoard. Check your connection and try again.";
    case 'timeout':
      return 'LiftBoard is slow to respond. Please try again.';
    case 'api':
      if (error.code === 'RATE_LIMITED') {
        return 'Too many attempts. Please wait a moment and try again.';
      }
      if (error.code === 'VALIDATION_FAILED') {
        return 'Please fix the highlighted fields.';
      }
      if (error.status !== undefined && error.status >= 500) {
        return 'Something went wrong on our side. Please try again.';
      }
      // Our server's messages are written to be shown to users.
      return error.message;
  }
}
