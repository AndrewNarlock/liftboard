import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { ActivityIndicator, Text } from 'react-native';

import type { ApiFailure } from '@/api/errors';
import type { FollowSuggestions, PeopleSearchResult } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { useDebouncedValue } from '../gyms/useDebouncedValue';

import { PersonRow } from './PersonRow';
import { getSuggestions, searchPeople } from './socialApi';

/** Shortest search the server accepts. */
export const MIN_SEARCH = 2;

/**
 * Finding lifters (docs/PLAN.md section 14.5): search by part of a username or display name, and,
 * before typing, lifters who train at your gyms.
 */
export function PeopleSearchScreen() {
  const { colors } = useTheme();
  const [text, setText] = useState('');
  const query = useDebouncedValue(text.trim(), 300);
  const searching = query.length >= MIN_SEARCH;

  const results = useQuery<PeopleSearchResult, ApiFailure>({
    queryKey: ['people', 'search', query],
    queryFn: () => searchPeople(query),
    enabled: searching,
  });
  const suggestions = useQuery<FollowSuggestions, ApiFailure>({
    queryKey: ['people', 'suggestions'],
    queryFn: () => getSuggestions(),
    enabled: !searching,
  });

  return (
    <Screen title="Find lifters">
      <TextField label="Search by name" value={text} onChangeText={setText} autoCapitalize="none" autoCorrect={false} maxLength={30} />
      {searching ? (
        <>
          {results.isPending ? <ActivityIndicator accessibilityLabel="Searching" color={colors.primary} /> : null}
          {results.isError ? <FormMessage message={submitMessage(results.error)} /> : null}
          {results.isSuccess && results.data.people.length === 0 ? (
            <Text style={{ color: colors.textMuted }}>No lifters found. Private profiles show up only once you follow them.</Text>
          ) : null}
          {results.data?.people.map((person) => (
            <PersonRow key={person.username} username={person.username} displayName={person.displayName} avatarUrl={person.avatarUrl} />
          ))}
        </>
      ) : (
        <>
          <Text accessibilityRole="header" style={{ color: colors.text, fontSize: 18, fontWeight: '700' }}>
            Lifters at your gyms
          </Text>
          {suggestions.isPending ? <ActivityIndicator accessibilityLabel="Loading suggestions" color={colors.primary} /> : null}
          {suggestions.isError ? <FormMessage message={submitMessage(suggestions.error)} /> : null}
          {suggestions.isSuccess && suggestions.data.suggestions.length === 0 ? (
            <Text style={{ color: colors.textMuted }}>Log lifts at a gym to see who else trains there.</Text>
          ) : null}
          {suggestions.data?.suggestions.map((s) => (
            <PersonRow
              key={s.lifter.username}
              username={s.lifter.username}
              displayName={s.lifter.displayName}
              avatarUrl={s.lifter.avatarUrl}
              detail={`${s.liftsAtYourGyms} ${s.liftsAtYourGyms === 1 ? 'lift' : 'lifts'} at your gyms`}
            />
          ))}
        </>
      )}
    </Screen>
  );
}
