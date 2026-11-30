import type { BeatThis, Board, BoardOptions, BoardRow, GymRecords, LiftPage, LifterStats, Post, PostPage, PublicProfile, Relationship } from '@/api/schema';

/** API bodies shared by many tests. */

/** Stats for a lifter with no lifts yet. */
export function emptyStats(username = 'sam_lifts'): LifterStats {
  return { username, bests: [], progress: [], records: [] };
}

/** A lift history with no lifts. */
export const EMPTY_LIFTS: LiftPage = { lifts: [] };

/** A gym with no records. */
export const EMPTY_RECORDS: GymRecords = { records: [] };

/** Filter choices as the server sends them, with the Verified board off. */
export const BOARD_OPTIONS: BoardOptions = {
  ageGroups: [
    { value: 'AGE_18_24', label: '18-24' },
    { value: 'AGE_25_29', label: '25-29' },
    { value: 'AGE_30_34', label: '30-34' },
    { value: 'AGE_60_PLUS', label: '60+' },
  ],
  divisions: [
    {
      division: 'MEN',
      weightClasses: [
        { code: '83', label: '83 kg' },
        { code: '120+', label: '120+ kg' },
      ],
    },
    { division: 'WOMEN', weightClasses: [{ code: '63', label: '63 kg' }] },
    { division: 'OPEN', weightClasses: [{ code: '83', label: '83 kg' }] },
  ],
  verifiedBoardEnabled: false,
};

/** One board row. */
export function boardRow(rank: number, username: string, overrides: Partial<BoardRow> = {}): BoardRow {
  return {
    rank,
    lifter: { username, displayName: undefined, avatarUrl: undefined, canOpenProfile: true },
    scoreKg: 200 - rank * 10,
    weightKg: 200 - rank * 10,
    reps: 1,
    ageGroup: 'AGE_30_34',
    weightClass: '83',
    division: 'OPEN',
    achievedAt: '2026-11-20T10:00:00Z',
    liftId: `lift-${rank}`,
    isViewer: false,
    ...overrides,
  };
}

/** A board page. */
export function board(rows: BoardRow[], overrides: Partial<Board> = {}): Board {
  return { board: 'SQUAT', tier: 'UNVERIFIED', rows, ...overrides };
}

/** A "Beat this" card with nobody in the bracket. */
export function emptyBeatThis(overrides: Partial<BeatThis> = {}): BeatThis {
  return {
    board: 'SQUAT',
    bracket: { division: 'OPEN', ageGroup: 'AGE_30_34', weightClass: '83' },
    youLead: false,
    targets: [],
    ...overrides,
  };
}

/** A page with no posts. */
export const EMPTY_POSTS: PostPage = { posts: [] };

/** Strangers: no follows either way, no block. */
export const NO_RELATIONSHIP: Relationship = { following: 'NONE', followedBy: 'NONE', friends: false, blocking: false };

/** Another lifter's public profile, as the server sends it. */
export function publicProfile(username: string, overrides: Partial<PublicProfile> = {}): PublicProfile {
  return {
    username,
    displayName: undefined,
    isPrivate: false,
    isSelf: false,
    memberSince: '2026-11-01T00:00:00Z',
    followersCount: 0,
    followingCount: 0,
    friendsCount: 0,
    relationship: NO_RELATIONSHIP,
    ...overrides,
  };
}

/** A post, as the server sends it. */
export function post(id: string, overrides: Partial<Post> = {}): Post {
  return {
    id,
    kind: 'TEXT',
    audience: 'PUBLIC',
    author: { username: 'kim', displayName: 'Kim' },
    body: `Post ${id}`,
    likeCount: 0,
    commentCount: 0,
    likedByMe: false,
    isMine: false,
    createdAt: '2026-11-27T10:00:00Z',
    ...overrides,
  };
}
