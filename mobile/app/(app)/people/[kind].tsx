import { useLocalSearchParams } from 'expo-router';

import { PeopleListScreen } from '@/features/social/PeopleListScreen';
import { parsePeopleListKind } from '@/features/social/routeParams';

/** A list of lifters: `followers` or `following` (with `?username=`), or your `friends`, `requests` or `blocked`. */
export default function PeopleListRoute() {
  const { kind, username } = useLocalSearchParams<{ kind: string; username?: string }>();
  return <PeopleListScreen kind={parsePeopleListKind(kind)} username={username} />;
}
