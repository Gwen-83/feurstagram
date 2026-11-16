package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

/** The per-response lifecycle: which responses are filtered, and that no state outlives them. */
public class ResponseFilterTest {

    private static final URI TIMELINE = URI.create("https://i.instagram.com/api/v1/feed/timeline/");
    private static final String CONTENT = "{\"feed_items\":[{\"secret\":1}],\"more_available\":true,\"status\":\"ok\"}";

    private static ByteBuffer body(String text) {
        return ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String text(ByteBuffer buffer) {
        byte[] bytes = new byte[buffer.remaining()];
        buffer.duplicate().get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    @Test
    public void onlySuccessfulResponsesAreFiltered() {
        for (int status : new int[]{200, 204, 400, 401, 403, 429, 500}) {
            Object dispatcher = new Object();
            ResponseFilter.start(dispatcher, TIMELINE, status);
            ByteBuffer in = body(CONTENT);
            ByteBuffer out = ResponseFilter.onBody(dispatcher, null, in);
            if (status < 300) {
                assertNotSame("HTTP " + status, in, out);
                assertEquals("{\"feed_items\":[],\"more_available\":false,\"status\":\"ok\"}", text(out));
            } else {
                assertSame("HTTP " + status, in, out);
            }
            ResponseFilter.onComplete(dispatcher);
            assertSame("state leaked", in, ResponseFilter.onBody(dispatcher, null, in));
        }
    }

    @Test
    public void unhiddenSurfacesAndTelemetryPassAsIs() {
        for (String url : new String[]{"https://i.instagram.com/api/v1/logging/client_event/",
                "https://i.instagram.com/api/v1/media/123/seen/", "https://i.instagram.com/api/v1/direct_v2/inbox/",
                "https://i.instagram.com/api/v1/async_critical_notices/", "https://example.com/api/v1/feed/timeline/"}) {
            Object dispatcher = new Object();
            ResponseFilter.start(dispatcher, URI.create(url), 200);
            ByteBuffer in = body(CONTENT);
            assertSame(url, in, ResponseFilter.onBody(dispatcher, null, in));
            ResponseFilter.onComplete(dispatcher);
        }
    }

    @Test
    public void concurrentResponsesKeepTheirOwnState() {
        Object a = new Object(), b = new Object();
        int before = ResponseFilter.activeCount();
        ResponseFilter.start(a, TIMELINE, 200);
        ResponseFilter.start(b, TIMELINE, 403);
        ByteBuffer first = body("{\"items\":[{\"x\":");
        ResponseFilter.onBody(a, null, first);
        assertSame("cross-request state", first, ResponseFilter.onBody(b, null, first));
        // The rest of a's body continues where its first chunk stopped.
        assertEquals(",\"status\":\"ok\"}", text(ResponseFilter.onBody(a, null, body("1}],\"status\":\"ok\"}"))));
        ResponseFilter.onError(a);
        assertSame("error state leaked", first, ResponseFilter.onBody(a, null, first));
        ResponseFilter.onComplete(b);
        assertEquals(before, ResponseFilter.activeCount());
    }

    @Test
    public void nullsAreHarmless() {
        Object dispatcher = new Object();
        ResponseFilter.start(dispatcher, null, 200);
        assertSame(null, ResponseFilter.onBody(dispatcher, null, null));
        ResponseFilter.onComplete(dispatcher);
        ResponseFilter.onError(new Object());
    }
}
