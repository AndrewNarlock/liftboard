import { useMutation } from '@tanstack/react-query';

import { callApiNoContent } from '@/api/call';
import { api, type ApiClient } from '@/api/client';
import type { ApiFailure } from '@/api/errors';
import type { ReportRequest } from '@/api/schema';

/** What can be reported. */
export type ReportTargetType = ReportRequest['targetType'];

/** Why something is reported. */
export type ReportReason = ReportRequest['reason'];

/** The reasons in the words the app shows, with the ones that fit each kind of target. */
export const REPORT_REASONS: readonly {
  readonly value: ReportReason;
  readonly label: string;
  readonly for: readonly ReportTargetType[];
}[] = [
  { value: 'FAKE_LIFT', label: 'The lift looks fake', for: ['LIFT', 'POST'] },
  { value: 'SPAM', label: 'Spam or a scam', for: ['POST', 'COMMENT', 'USER'] },
  { value: 'HARASSMENT', label: 'Bullying or harassment', for: ['POST', 'COMMENT', 'USER'] },
  { value: 'HATE', label: 'Hate speech or slurs', for: ['POST', 'COMMENT', 'USER'] },
  { value: 'SEXUAL', label: 'Nudity or sexual content', for: ['POST', 'COMMENT', 'USER'] },
  { value: 'VIOLENCE', label: 'Violence or threats', for: ['POST', 'COMMENT', 'USER'] },
  { value: 'SELF_HARM', label: 'Self-harm or suicide', for: ['POST', 'COMMENT', 'USER'] },
  { value: 'IMPERSONATION', label: 'Pretending to be someone else', for: ['USER'] },
  { value: 'OTHER', label: 'Something else', for: ['POST', 'COMMENT', 'USER', 'LIFT'] },
];

/**
 * The reasons that fit one kind of target, in the order shown.
 *
 * @param type what is being reported
 */
export function reasonsFor(type: ReportTargetType) {
  return REPORT_REASONS.filter((reason) => reason.for.includes(type));
}

/**
 * Sends a report to the moderators. Reporting the same thing twice is fine; the server keeps one.
 *
 * @throws ApiFailure on failure
 */
export function sendReport(body: ReportRequest, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/reports', { body }));
}

/** Sends a report. */
export function useSendReport() {
  return useMutation<void, ApiFailure, ReportRequest>({ mutationFn: (body) => sendReport(body) });
}
