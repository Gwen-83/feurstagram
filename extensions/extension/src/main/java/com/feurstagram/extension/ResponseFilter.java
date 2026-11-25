package com.feurstagram.extension;

import android.util.Log;

import java.net.URI;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Hides blocked surfaces after Instagram has received them, without touching the
 * request: the feed, stories, Explore, Reels, suggestion and ad requests go out
 * and come back as on stock Instagram, and only the delivered lists of a
 * successful (2xx) response are emptied ({@link JsonContentFilter}). HTTP errors,
 * checkpoints and security notices keep their native payload.
 *
 * Called from Tigon's response callback dispatcher (see NetworkBlockPatch): once
 * when the response headers arrive, for every body chunk, then on completion or
 * failure. A dispatcher belongs to one request, including its ordered body
 * callbacks, so it keys the per-response state.
 */
public final class ResponseFilter {

    private ResponseFilter() {}

    // Weak keys also release the state if a cancellation never dispatches a terminal event.
    private static final Map<Object, State> RESPONSES =
            Collections.synchronizedMap(new WeakHashMap<Object, State>());

    /** Replaced with a direct, version-resolved field read by the patch. */
    static URI requestUri(Object request) {
        return null;
    }

    /** Replaced with a direct, version-resolved field read by the patch. */
    static int responseStatus(Object response) {
        return 0;
    }

    /** Response headers arrived. */
    public static void onResponse(Object dispatcher, Object response, Object request) {
        Health.seen(Health.Hook.RESPONSES);
        try {
            start(dispatcher, requestUri(request), responseStatus(response));
        } catch (Throwable t) {
            RESPONSES.remove(dispatcher);
        }
    }

    /** One body chunk: returned as is, or with the hidden lists emptied. */
    public static ByteBuffer onBody(Object dispatcher, Object request, ByteBuffer body) {
        State state = RESPONSES.get(dispatcher);
        if (state == null || body == null) return body;
        if (state.waitForOpenedReel) {
            state.waitForOpenedReel = false;
            Block.awaitOpenedReels();
        }
        state.received += body.remaining();
        ByteBuffer delivered = body;
        if (state.filter != null) {
            try {
                delivered = state.filter.filter(body);
            } catch (Throwable t) {
                // Never break Instagram's transport over a shape we did not expect:
                // the rest of this response goes through untouched.
                state.filter = null;
            }
        }
        state.delivered += delivered.remaining();
        return delivered;
    }

    public static void onComplete(Object dispatcher) {
        finish(dispatcher, "complete");
    }

    public static void onError(Object dispatcher) {
        finish(dispatcher, "error");
    }

    /** {@link #onResponse} once the request and response fields are read. */
    static void start(Object dispatcher, URI uri, int status) {
        Block.Reason reason = status >= 200 && status < 300 ? Block.hiddenReason(uri) : null;
        if (reason != null) Block.countHidden(reason);
        // An opened reel's own request is followed to its end, see Block.awaitOpenedReels.
        boolean openedReel = Block.isOpenedReel(uri);
        if (reason != null || openedReel || DebugBridge.isNetworkTraceEnabled()) {
            State state = new State(uri, status, reason != null);
            state.uri = uri;
            state.waitForOpenedReel = reason != null && Block.isReelChaining(uri);
            RESPONSES.put(dispatcher, state);
        } else {
            RESPONSES.remove(dispatcher);
        }
    }

    /** Responses being followed right now. */
    static int activeCount() {
        return RESPONSES.size();
    }

    private static void finish(Object dispatcher, String event) {
        State state = RESPONSES.remove(dispatcher);
        if (state != null && Block.isOpenedReel(state.uri)) Block.openedReelDone(state.uri);
        if (state != null && DebugBridge.isNetworkTraceEnabled()) {
            Log.i("FeurResponse", event + " http=" + state.status + " received=" + state.received
                    + " delivered=" + state.delivered + " removed="
                    + (state.filter == null ? 0 : state.filter.removed) + " " + state.path
                    + (state.filter == null ? "" : " keys=" + state.filter.keySummary()));
        }
    }

    private static final class State {
        final String path;
        final int status;
        JsonContentFilter filter;
        long received, delivered;
        URI uri;
        boolean waitForOpenedReel;

        State(URI uri, int status, boolean hide) {
            String p = uri == null ? null : uri.getPath();
            path = p == null ? "" : p;
            this.status = status;
            filter = hide ? new JsonContentFilter(path.contains("/ads/graphql")) : null;
        }
    }
}
