import type { PeopleListKind } from './socialApi';

const KINDS: readonly PeopleListKind[] = ['followers', 'following', 'friends', 'requests', 'blocked'];

/**
 * Reads which list of people to show from a route parameter (always a string).
 *
 * @returns the list; an unknown value falls back to your friends
 */
export function parsePeopleListKind(value: string | undefined): PeopleListKind {
  return KINDS.find((kind) => kind === value) ?? 'friends';
}
