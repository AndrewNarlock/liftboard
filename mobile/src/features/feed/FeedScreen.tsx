import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import { ChoiceGroup } from '@/components/ChoiceGroup';
import { FormMessage } from '@/components/FormMessage';
import { IconButton } from '@/components/IconButton';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { locateUser } from '../gyms/location';
import { useMyProfile } from '../profile/useMyProfile';

import type { FeedLocation, FeedTab } from './feedApi';
import { PostCard } from './PostCard';
import { useFeed } from './useFeed';

const TABS = [
  { value: 'FOLLOWING', label: 'Following' },
  { value: 'FRIENDS', label: 'Friends' },
  { value: 'NEARBY', label: 'Nearby' },
] as const;

const EMPTY: Record<FeedTab, string> = {
  FOLLOWING: 'Nothing here yet. Follow lifters from a gym board or find people to see their posts.',
  FRIENDS: 'No posts from friends yet. Friends are lifters who follow you back.',
  NEARBY: 'No posts about gyms near you yet. Log a lift and post it to start things off.',
};

/**
 * The feed (docs/PLAN.md section 5.5): Following, Friends and Nearby tabs, newest first, 20 posts a
 * page; pull down to refresh. Nearby uses the phone's location if the app already has permission
 * (it is sent with the request and never stored); otherwise the server uses the gym of the latest
 * lift.
 */
export function FeedScreen() {
  const { colors } = useTheme();
  const [tab, setTab] = useState<FeedTab>('FOLLOWING');
  const [location, setLocation] = useState<FeedLocation | null | undefined>(undefined);
  const me = useMyProfile();
  const unit = me.data?.unitPreference ?? 'KG';

  useEffect(() => {
    if (tab !== 'NEARBY' || location !== undefined) {
      return;
    }
    let active = true;
    void locateUser(false).then((result) => {
      if (active) {
        setLocation(result.status === 'granted' ? result.position : null);
      }
    });
    return () => {
      active = false;
    };
  }, [tab, location]);

  const waitingForLocation = tab === 'NEARBY' && location === undefined;
  const feed = useFeed(tab, tab === 'NEARBY' ? location ?? null : null, !waitingForLocation);
  const posts = feed.data?.pages.flatMap((page) => page.posts) ?? [];

  return (
    <Screen
      title="Feed"
      edges={['top', 'left', 'right']}
      onRefresh={feed.isSuccess ? () => void feed.refetch() : undefined}
      refreshing={feed.isRefetching && !feed.isFetchingNextPage}
      actions={
        <>
          <IconButton icon="user-plus" label="Find lifters" onPress={() => router.push('/people/search')} />
          <IconButton icon="edit" label="New post" onPress={() => router.push('/posts/new')} />
        </>
      }
    >
      <ChoiceGroup label="Show" hideLabel choices={TABS} value={tab} onChange={setTab} />
      {feed.isPending ? <ActivityIndicator accessibilityLabel="Loading posts" color={colors.text} /> : null}
      {feed.isError ? (
        <>
          <FormMessage message={submitMessage(feed.error)} />
          <PrimaryButton label="Try again" variant="secondary" onPress={() => void feed.refetch()} />
        </>
      ) : null}
      {feed.isSuccess && posts.length === 0 ? <Text style={[styles.empty, { color: colors.textMuted }]}>{EMPTY[tab]}</Text> : null}
      {posts.length > 0 ? (
        <View>
          {posts.map((post) => (
            <PostCard key={post.id} post={post} unit={unit} />
          ))}
        </View>
      ) : null}
      {feed.hasNextPage ? (
        <PrimaryButton label="Show more posts" variant="secondary" size="sm" loading={feed.isFetchingNextPage} onPress={() => void feed.fetchNextPage()} />
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  empty: { fontSize: 15, lineHeight: 21 },
});
