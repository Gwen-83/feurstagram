package com.feurstagram.extension;

import android.util.Log;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * Content policy, and the request blocks.
 *
 * Hidden content surfaces (feed, stories, Explore, Reels, suggestions) are not
 * blocked at the request: Instagram sends its requests as usual and
 * {@link ResponseFilter} empties the delivered lists once the response arrives
 * ({@link #hiddenReason}). An app that never loads its feed and fails every
 * request in a loop looks nothing like a stock client.
 *
 * {@link #throwIfBlocked}, invoked from Instagram's TigonServiceLayer just after
 * each request URI is materialised, cancels ads, Instagram promotions and the
 * trackers of the two privacy levels, all on by default. Throwing an IOException
 * there makes Instagram treat the request as a network failure. Security and
 * account notices ({@code /async_critical_notices/}) are never cancelled.
 */
public final class Block {

    private Block() {}

    /** Account/user recommendation surfaces ("Suggested for you", chaining, ...). */
    static final String[] SUGGESTED = {
            "/discover/ayml/",
            "/discover/sectioned_ayml/",
            "/discover/chaining/",
            "/discover/recommended_accounts_for_category/",
            "/discover/suggested_businesses/",
            "/discover/recs_from_friends_suggestions/",
            "/discover/recs_from_friends_user_info/",
            "/discover/surface_with_su/",
            "/discover/fetch_suggestion_details/",
            "/discover/account_discovery/",
            "/discover/reshare_suggestions/",
            "/discover/suggested_user_survey/",
            "/fbsearch/accounts_recs/",
            "/friendships/feed_favorites_suggestions/",
            "/friendships/share_to_friends_story_suggested_users/",
            "/direct_v2/search_friending_suggestions/",
            "/business/discovery/suggest_business/",
    };

    /**
     * Feed-item JSON type tokens for ad/promo units injected inline into the
     * timeline payload. Gated on the Ads toggle. {@code media_or_ad} (regular
     * posts) is deliberately absent — dropping it would empty the whole feed.
     */
    private static final String[] AD_FEED_UNITS = {
            "ad4ad",
            "intent_aware_ad_pivot",
            "stand_alone_multi_ad_pivot",
    };

    /**
     * Feed-item JSON type tokens for suggested / "netego" units injected inline
     * into the timeline payload. Gated on the Suggested toggle.
     */
    private static final String[] SUGGESTED_FEED_UNITS = {
            "clips_netego",
            "stories_netego",
            "bloks_netego",
            "in_feed_survey",
            "suggested_users",
            "suggested_top_accounts",
            "suggested_igd_channels",
    };

    /**
     * Garbage type token returned for a blocked unit. It matches no real case in
     * Instagram's feed-item parser, so the unit falls through to the parser's
     * "unknown FeedItem type" branch and is dropped without a crash.
     */
    private static final String INVALID_FEED_TYPE = "feurstagram_blocked";

    /** Ad-delivery surfaces injected into feed, stories, profile, DMs, explore, commerce. */
    static final String[] ADS = {
            "/api/v1/ads/",
            "/feed/async_ads_ranking/",
            "/feed/contextual_multi_ads/",
            "/feed/shop_everything_feed_of_ads",
            "/feed/user_interests_contextual_feed_of_ads/",
            "/clips/ads_discover_sync_flow/",
            "/discover/chaining_experience_contextual_ads/",
            "/discover/chaining_experience_notification_ads/",
            "/direct_v2/ads_for_ctd_ads_thread_view/",
            "/direct_v2/should_show_ad_responses_tab/",
            "/profile_ads/get_profile_ads/",
            "/stories/stories_high_intent_discovery_ads/",
            "/stories/stories_intent_aware_ads/",
            "/commerce/product_collections/ads_collection_page/",
    };

    /** The Reels tab and the reels chained after one. */
    static final String[] REELS = {
            "/clips/home/",
            "/clips/discover",
            "/clips/get_blend_medias/",
    };

    /**
     * Story ads, injected between the stories of the people you follow (and in
     * the reels viewer). They follow the Ads toggle, not Reels: with Reels hidden
     * and ads allowed they stay, and with ads blocked they go even when Reels and
     * Stories are shown (upstream #177-#185). Filtered on arrival, not cancelled,
     * so the stories viewer never sees a failed request. No trailing slash: the
     * family has a "_www" sibling (/feed/injected_reels_media_www/).
     */
    static final String[] INJECTED_ADS = {
            "/feed/injected_reels_media",
    };

    /**
     * Telemetry, analytics and commerce paths cut by the privacy mode (level 2),
     * on by default. Each needle is a path
     * segment specific enough not to catch a content endpoint: "/data/" or
     * "/session/" would, and took legitimate requests down with them.
     * {@code /async_critical_notices/} is on no list: it carries security and
     * account notices the user must see.
     */
    static final String[] PRIVACY_TRACKING_PATHS = {
            "/telemetry/",
            "/analytics/",
            "/metrics/",
            "/tracking/",
            "/attribution/",
            "/device_register/",
            "/api/v1/insights/",
            "/api/v1/measure/",
            "/logging/",
            "/api/v1/stats/",
            "/async_ads_privacy/",
            "/api/v1/commerce/",
            "/api/v1/shopping/",
            "/api/v1/sellable_items/",
            // Measured on Instagram 456 (upstream 456.0.0.53.78): Pigeon/Falco event
            // batches go to <host>/pigeon_nest or <host>/logging_client_events
            // (graph.instagram.com, graph.facebook.com). Matched as paths: a URI's
            // path never holds the host.
            "/pigeon_nest",
            "/logging_client_events",
            // Which experiment flags the app read, uploaded as its own log.
            "/launcher/mobileconfiglogging/",
            // Impressions of the activity feed's rows.
            "/news/log/",
            // Meta's ad-measurement pixel, injected into pages of the in-app browser.
            "/fbevents.js",
    };

    /**
     * Extra endpoints cut by the very strict privacy mode (level 3), on by
     * default. The most visible to Instagram: some carry performance data, uploads or the
     * "seen" receipts of media. A client that never reports what it showed is easy
     * to tell from a stock one. The seen entry is the form shown on the Privacy
     * page; it never matches as a needle and is caught by {@link #isMediaSeen}.
     * Meta's client-events sink ({@code logging_client_events}) moved to level 2
     * with the other Pigeon/Falco batches.
     */
    static final String[] STRICT_PRIVACY_TRACKS = {
            "/fb_telemetry/",
            "/performance/",
            "/event_logging/",
            "/fizz/",
            "/api/v1/ads/",
            "/api/v1/fbupload/",
            "/api/v1/media/<id>/seen/",
    };

    /**
     * Instagram's own promotions: "Boost this post", "Try this feature" and the
     * like, fetched in batches by its QuickPromotion client
     * ({@code qp/batch_fetch/}, present in Instagram 455). On by default; it
     * is cut at the request, not filtered.
     */
    static final String[] PROMOTIONS = {
            "/qp/batch_fetch/",
    };

    /**
     * Why a request was blocked or a response hidden, for the counts of the
     * Privacy page and the report.
     */
    enum Reason {
        CONTENT("Surfaces you hid (feed, stories, Explore, Reels)", true),
        SUGGESTED("Suggestions", true),
        ADS("Ads", false),
        PROMOTIONS("Instagram promotions", false),
        PRIVACY("Tracking (privacy mode)", false),
        STRICT("Tracking (very strict privacy)", false),
        GHOST("Story views (ghost mode)", false),
        COMMENTS("Comment lists", false);

        final String label;
        /** Filtered after reception (the request went out) rather than cancelled. */
        final boolean hidden;

        Reason(String label, boolean hidden) {
            this.label = label;
            this.hidden = hidden;
        }
    }

    private static final AtomicIntegerArray BLOCKED = new AtomicIntegerArray(Reason.values().length);

    /** Requests blocked, or responses hidden, for this reason since launch. */
    static int blockedCount(Reason reason) {
        return BLOCKED.get(reason.ordinal());
    }

    static void countHidden(Reason reason) {
        BLOCKED.incrementAndGet(reason.ordinal());
    }

    /**
     * Whether a successful response to this request is hidden, and why; null when
     * it goes through. Only Instagram's own API hosts: a look-alike host or a CDN
     * keeps its bytes.
     */
    static Reason hiddenReason(URI uri) {
        if (uri == null) return null;
        String host = uri.getHost();
        String path = uri.getPath();
        if (host == null || path == null) return null;
        host = host.toLowerCase(Locale.ROOT);
        if (!host.equals("instagram.com") && !host.endsWith(".instagram.com")) return null;
        if ((Config.isFeedBlocked() && path.contains("/feed/timeline/"))
                || (Config.isStoriesBlocked() && path.contains("/feed/reels_tray"))
                || (Config.isExploreBlocked() && path.contains("/discover/topical_explore"))
                || (Config.isReelsBlocked() && containsAny(path, REELS))) {
            return Reason.CONTENT;
        }
        if (Config.isSuggestedBlocked() && containsAny(path, SUGGESTED)) return Reason.SUGGESTED;
        if (Config.isAdsBlocked() && (containsAny(path, ADS) || containsAny(path, INJECTED_ADS))) {
            return Reason.ADS;
        }
        return null;
    }

    /**
     * Words of tracking endpoints. A request whose path has one and that went
     * through anyway is counted and its path kept (a few, ids masked): that is
     * how tracking Instagram moved to a new endpoint shows up, privacy mode on
     * or off, without a debug build.
     */
    private static final String[] TRACKING_WORDS = {
            "logging", "telemetry", "analytics", "metrics", "tracking", "attribution",
    };
    private static final int MAX_LET_THROUGH_PATHS = 8;
    private static final AtomicInteger LET_THROUGH = new AtomicInteger();
    private static final Set<String> LET_THROUGH_PATHS =
            Collections.synchronizedSet(new LinkedHashSet<String>());

    /** Tracking-like requests that were not blocked since launch. */
    static int letThroughCount() {
        return LET_THROUGH.get();
    }

    /** A few of their paths, numeric ids masked. */
    static List<String> letThroughPaths() {
        synchronized (LET_THROUGH_PATHS) {
            return new ArrayList<>(LET_THROUGH_PATHS);
        }
    }

    /**
     * Request hook: throw if this request is cancelled (ads, promotions, privacy
     * levels). Hidden content surfaces are not cancelled here: their responses
     * are filtered on arrival ({@link #hiddenReason}).
     */
    public static void throwIfBlocked(URI uri) throws IOException {
        Health.seen(Health.Hook.NETWORK);
        if (uri == null) return;
        String path = uri.getPath();
        if (path == null) return;

        // Debug builds only (see DebugBridge): logs every path Instagram asks for,
        // which is how a surface that started arriving over a new endpoint gets
        // found. Always false in a release build.
        if (DebugBridge.isNetworkTraceEnabled()) Log.i("FeurNet", path);

        if (isOpenedReel(uri)) openedReelStarted(uri);

        // Ghost mode and Comments: off by default, independent of the privacy levels.
        if (Config.isCommentsBlocked() && Comments.isCommentList(path)) throw blocked(Reason.COMMENTS);
        if (Ghost.hideStoryViews() && Ghost.isStorySeen(uri)) throw blocked(Reason.GHOST);

        // Ad deliveries never leave the phone. Sponsored units that come inside a
        // content response (feed, stories) are still dropped on arrival.
        if (Config.isAdsBlocked() && containsAny(path, ADS)) throw blocked(Reason.ADS);
        if (Config.isPromotionsBlocked() && containsAny(path, PROMOTIONS)) throw blocked(Reason.PROMOTIONS);

        // --- Privacy levels, both on by default (the strict one implies the first) ---
        boolean strict = Config.isStrictPrivacyModeEnabled();
        if ((strict || Config.isPrivacyModeEnabled()) && containsAny(path, PRIVACY_TRACKING_PATHS)) {
            throw blocked(Reason.PRIVACY);
        }
        if (strict && (containsAny(path, STRICT_PRIVACY_TRACKS) || isMediaSeen(path))) {
            throw blocked(Reason.STRICT);
        }

        if (containsAny(path, TRACKING_WORDS)) {
            LET_THROUGH.incrementAndGet();
            if (LET_THROUGH_PATHS.size() < MAX_LET_THROUGH_PATHS) {
                LET_THROUGH_PATHS.add(path.replaceAll("\\d{4,}", "<id>"));
            }
        }
    }

    // --- A reel opened on its own (a link, a share in a story or a DM) ------------

    /**
     * The reel viewer opened on one reel asks for that reel ({@code /clips/items/}
     * with its id) and, at the same time, for the reels to scroll to after it
     * ({@code /clips/discover/stream/}). With Reels blocked the second one comes back
     * empty, and after a cache wipe it can land first: the viewer then has nothing
     * at all to show and fails ("Something went wrong", upstream #184), while a
     * second tap works from the cache. So an emptied stream waits for the opened
     * reel's own request to finish first, never longer than {@link #OPENED_REEL_WAIT_MS}.
     */
    static final long OPENED_REEL_WAIT_MS = 2500L;
    /** How long a started request counts as in flight if its end is never seen. */
    private static final long OPENED_REEL_STALE_MS = 6000L;
    private static final java.util.Map<URI, Long> OPENED_REELS = new java.util.HashMap<>();

    static boolean isOpenedReel(URI uri) {
        if (uri == null) return false;
        String path = uri.getPath();
        String query = uri.getRawQuery();
        return path != null && path.contains("/clips/items/") && query != null && query.contains("clips_media_ids");
    }

    static boolean isReelChaining(URI uri) {
        return uri != null && uri.getPath() != null && uri.getPath().contains("/clips/discover/stream/");
    }

    static void openedReelStarted(URI uri) {
        synchronized (OPENED_REELS) {
            OPENED_REELS.put(uri, System.currentTimeMillis());
        }
    }

    static void openedReelDone(URI uri) {
        synchronized (OPENED_REELS) {
            if (OPENED_REELS.remove(uri) != null) OPENED_REELS.notifyAll();
        }
    }

    /** Wait (bounded) until no opened-reel request is in flight. */
    static void awaitOpenedReels() {
        long deadline = System.currentTimeMillis() + OPENED_REEL_WAIT_MS;
        synchronized (OPENED_REELS) {
            while (true) {
                long now = System.currentTimeMillis();
                java.util.Iterator<Long> started = OPENED_REELS.values().iterator();
                while (started.hasNext()) {
                    if (now - started.next() > OPENED_REEL_STALE_MS) started.remove();
                }
                if (OPENED_REELS.isEmpty() || now >= deadline) return;
                try {
                    OPENED_REELS.wait(deadline - now);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /**
     * Feed-item parse hook: invoked from Instagram's feed-item deserialiser with
     * each item's JSON type token. Returns an invalid token when that unit should
     * be hidden (so the parser skips it), or the token unchanged otherwise.
     */
    public static String replaceFeedItemType(String key) {
        if (key == null) return null;
        // A new unit starts: whatever media it wraps is parsed right after this.
        MEDIA_IS_AD.get()[0] = false;
        Health.seen(Health.Hook.FEED_UNITS);
        // A hidden feed drops every unit: the timeline response is already emptied
        // on arrival, this also covers units reaching the parser some other way.
        boolean drop = Config.isFeedBlocked()
                || (Config.isAdsInFeedBlocked() && equalsAny(key, AD_FEED_UNITS))
                || (Config.isSuggestedInFeedBlocked() && equalsAny(key, SUGGESTED_FEED_UNITS));
        // Debug builds only (see DebugBridge): shows every unit type the timeline
        // actually contains and whether it was dropped — the way to tell a patch
        // that no longer runs from one whose unit list is out of date.
        if (DebugBridge.isNetworkTraceEnabled()) {
            Log.i("FeurFeed", (drop ? "drop " : "keep ") + key);
        }
        return drop ? INVALID_FEED_TYPE : key;
    }

    /**
     * JSON fields only a sponsored media carries. A sponsored post reaches the
     * timeline in the same {@code media_or_ad} unit as an organic one, so the
     * unit type cannot tell them apart; these fields can. {@code injected} holds
     * the "Sponsored" label and is on every ad, including the "ad break" ones;
     * {@code dr_ad_type} (direct-response ads) backs it up should it be renamed.
     * Organic posts carry other ad-sounding fields ({@code should_request_ads},
     * {@code is_paid_partnership}), which is why the list is this narrow.
     */
    private static final String[] AD_MEDIA_FIELDS = {
            "injected",
            "dr_ad_type",
    };

    /**
     * Whether the media being parsed on this thread is sponsored. Reset by
     * {@link #replaceFeedItemType} as each feed unit starts, set by
     * {@link #onMediaField}, read by {@link #filterFeedMedia} once the unit's
     * media is built. Parsing is synchronous on one thread, so a ThreadLocal
     * keeps concurrent feed and non-feed parses apart.
     */
    private static final ThreadLocal<boolean[]> MEDIA_IS_AD = new ThreadLocal<boolean[]>() {
        @Override protected boolean[] initialValue() { return new boolean[1]; }
    };

    /**
     * Media parse hook: called with every JSON field name of every media Instagram
     * parses, carousel children included (a child of an ad is an ad too).
     */
    public static void onMediaField(String key) {
        Health.seen(Health.Hook.AD_MEDIA);
        if (key != null && equalsAny(key, AD_MEDIA_FIELDS)) MEDIA_IS_AD.get()[0] = true;
    }

    /**
     * Feed-unit hook: called with the media a feed unit wraps, once parsed.
     * Returns null for a sponsored one when ads are blocked, which leaves the
     * unit empty — the same state as an unknown unit type, which Instagram drops.
     */
    public static Object filterFeedMedia(Object media) {
        boolean drop = media != null && MEDIA_IS_AD.get()[0] && Config.isAdsInFeedBlocked();
        if (DebugBridge.isNetworkTraceEnabled()) {
            Log.i("FeurFeed", (drop ? "drop " : "keep ")
                    + (MEDIA_IS_AD.get()[0] ? "sponsored media" : "media"));
        }
        return drop ? null : media;
    }

    /**
     * Name of the story-tray model's getter for {@code reel_type}. Obfuscated and
     * renamed every release, so the patch rewrites this body with the name it
     * finds in the model's serializer.
     */
    static String trayEntryTypeGetter() {
        return "";
    }

    /**
     * Story-tray hook: called with every entry Instagram's tray parser builds.
     * Returns null for a suggested account ({@code reel_type} "suggested_user")
     * when suggestions are blocked; the tray loop already skips entries that
     * parse to null, so the suggestion never reaches the tray. These come inside
     * the tray response itself, so the network block cannot catch them.
     */
    public static Object filterTrayEntry(Object entry) {
        Health.seen(Health.Hook.STORY_TRAY);
        if (entry == null || !Config.isSuggestedStoriesBlocked()) return entry;
        try {
            String getter = trayEntryTypeGetter();
            if (getter.isEmpty()) return entry;
            Object type = entry.getClass().getMethod(getter).invoke(entry);
            boolean drop = "suggested_user".equals(String.valueOf(type));
            if (DebugBridge.isNetworkTraceEnabled()) {
                Log.i("FeurTray", (drop ? "drop " : "keep ") + type);
            }
            return drop ? null : entry;
        } catch (Throwable t) {
            return entry; // never break the tray over a shape we did not expect
        }
    }

    private static boolean equalsAny(String value, String[] options) {
        for (String option : options) {
            if (option.equals(value)) return true;
        }
        return false;
    }

    private static boolean isMediaSeen(String path) {
        return path.contains("/api/v1/media/") && path.contains("/seen");
    }

    private static boolean containsAny(String path, String[] needles) {
        for (String needle : needles) {
            if (path.contains(needle)) return true;
        }
        return false;
    }

    private static IOException blocked(Reason reason) {
        BLOCKED.incrementAndGet(reason.ordinal());
        return new IOException("Blocked by Feurstagram");
    }
}
