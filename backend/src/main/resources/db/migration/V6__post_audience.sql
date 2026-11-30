-- Who a post is for (docs/adr/0014): everyone, which also puts it on the Nearby tab, or only the
-- author's followers. Nearby works by gym, so a post for everyone must name a gym.

ALTER TABLE posts ADD COLUMN audience text NOT NULL DEFAULT 'FOLLOWERS';

-- Existing posts keep who could see them, as far as the new rule allows: posts at a gym by public
-- profiles stay public; posts without a gym, or by followers-only profiles, become followers-only.
UPDATE posts p SET audience = 'PUBLIC'
FROM users u
WHERE u.id = p.user_id AND u.profile_visibility = 'PUBLIC' AND p.gym_id IS NOT NULL;

ALTER TABLE posts ALTER COLUMN audience DROP DEFAULT;

ALTER TABLE posts
    ADD CONSTRAINT posts_audience CHECK (audience IN ('PUBLIC', 'FOLLOWERS')),
    ADD CONSTRAINT posts_public_has_gym CHECK (audience <> 'PUBLIC' OR gym_id IS NOT NULL);
