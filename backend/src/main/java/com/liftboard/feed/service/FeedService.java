package com.liftboard.feed.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.feed.domain.FeedTab;
import com.liftboard.feed.repository.FeedQueries;
import com.liftboard.feed.service.FeedViews.PostPage;
import com.liftboard.gyms.domain.GeoPoint;
import com.liftboard.gyms.service.GymMapService;
import com.liftboard.lifts.service.LiftService;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The feed's tabs (docs/PLAN.md sections 5.5 and 6.4): Following, Friends and Nearby, 20 posts per
 * page with a cursor, newest first. Anyone in a block with the viewer never appears, and
 * followers-only authors appear only to their followers.
 */
@Service
@Transactional(readOnly = true)
public class FeedService {

    private final FeedQueries queries;
    private final LiftService lifts;
    private final GymMapService gyms;
    private final PostViewMapper mapper;
    private final FeedProperties properties;

    /**
     * Creates the service.
     *
     * @param queries the feed queries
     * @param lifts where the viewer last lifted, for Nearby without a location
     * @param gyms that gym's position
     * @param mapper turns rows into views
     * @param properties page sizes and the Nearby radius
     */
    public FeedService(FeedQueries queries, LiftService lifts, GymMapService gyms, PostViewMapper mapper,
            FeedProperties properties) {
        this.queries = queries;
        this.lifts = lifts;
        this.gyms = gyms;
        this.mapper = mapper;
        this.properties = properties;
    }

    /**
     * Reads one page of a feed tab.
     *
     * @param viewerId the caller
     * @param tab which tab
     * @param latitude for Nearby: the phone's latitude, or {@code null} to use the gym of the
     *     caller's latest lift. Never stored
     * @param longitude for Nearby: the phone's longitude; given together with {@code latitude}
     * @param cursor where the previous page ended, or {@code null}
     * @param limit posts per page, or {@code null} for the default
     * @return one page; Nearby with no location and no lifts is empty
     * @throws ApiException {@code VALIDATION_FAILED} for a bad location, cursor or limit
     */
    public PostPage page(UUID viewerId, FeedTab tab, Double latitude, Double longitude, String cursor, Integer limit) {
        Objects.requireNonNull(tab, "tab");
        return switch (tab) {
            case FOLLOWING, FRIENDS -> mapper.page(viewerId, tab.cursorKind(), cursor, limit,
                    (after, rows) -> queries.following(viewerId, tab == FeedTab.FRIENDS, after, rows));
            case NEARBY -> nearby(viewerId, latitude, longitude, cursor, limit);
        };
    }

    private PostPage nearby(UUID viewerId, Double latitude, Double longitude, String cursor, Integer limit) {
        Optional<GeoPoint> center = center(viewerId, latitude, longitude);
        if (center.isEmpty()) {
            mapper.limit(limit);
            PostViewMapper.cursor(FeedTab.NEARBY.cursorKind(), cursor);
            return new PostPage(List.of(), null);
        }
        GeoPoint point = center.get();
        return mapper.page(viewerId, FeedTab.NEARBY.cursorKind(), cursor, limit,
                (after, rows) -> queries.nearby(viewerId, point.latitude(), point.longitude(),
                        properties.nearbyRadiusKm() * 1000.0, properties.nearbyMaxGyms(), after, rows));
    }

    private Optional<GeoPoint> center(UUID viewerId, Double latitude, Double longitude) {
        if ((latitude == null) != (longitude == null)) {
            throw PostViewMapper.invalid("latitude", "latitude and longitude must be given together");
        }
        if (latitude != null) {
            try {
                return Optional.of(new GeoPoint(latitude, longitude));
            } catch (IllegalArgumentException e) {
                throw PostViewMapper.invalid("latitude", e.getMessage());
            }
        }
        return lifts.latestGymOf(viewerId).map(gymId -> gyms.get(gymId).position());
    }
}
