package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Random;

import org.junit.Test;

/**
 * The response filter sees a body in transport chunks of any size: every case is
 * fed whole and then in chunks of 1, 2, 3, 7 and 31 bytes, and must give the
 * same output each time.
 */
public class JsonContentFilterTest {

    private static final int[] CHUNKS = {Integer.MAX_VALUE, 1, 2, 3, 7, 31};

    private static byte[] run(byte[] input, int chunk, boolean adGraphQl) {
        JsonContentFilter filter = new JsonContentFilter(adGraphQl);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int offset = 0; offset < input.length; offset += chunk) {
            int length = Math.min(chunk, input.length - offset);
            // A direct, offset, read-only buffer, as a transport hands over.
            ByteBuffer buffer = ByteBuffer.allocateDirect(length + 4);
            buffer.position(2);
            buffer.put(input, offset, length);
            buffer.flip();
            buffer.position(2);
            ByteBuffer source = buffer.asReadOnlyBuffer();
            int position = source.position(), limit = source.limit();
            ByteBuffer result = filter.filter(source);
            assertEquals("source position", position, source.position());
            assertEquals("source limit", limit, source.limit());
            byte[] bytes = new byte[result.remaining()];
            result.get(bytes);
            out.write(bytes, 0, bytes.length);
        }
        return out.toByteArray();
    }

    private static void check(String input, String expected) {
        check(input, expected, false);
    }

    private static void check(String input, String expected, boolean adGraphQl) {
        byte[] raw = input.getBytes(StandardCharsets.UTF_8);
        for (int chunk : CHUNKS) {
            assertEquals("chunk " + chunk, expected,
                    new String(run(raw, chunk, adGraphQl), StandardCharsets.UTF_8));
        }
    }

    @Test
    public void rootDeliveryListsAreEmptiedAndPagingStops() {
        check("{\"feed_items\":[{\"caption\":\"é😃 \\\" } ]\",\"items\":[1,2]}],\"status\":\"ok\","
                        + "\"more_available\":true,\"paging_info\":{\"more_available\":true,\"max_id\":\"123\"}}",
                "{\"feed_items\":[],\"status\":\"ok\","
                        + "\"more_available\":false,\"paging_info\":{\"more_available\":false,\"max_id\":\"123\"}}");
    }

    /** /api/v1/ads/async_ads/: the ads injected client-side between Reels and Stories. */
    @Test
    public void injectedAdListsAreEmptiedAndTheirPagingStops() {
        check("{\"ad_media_items\":[{\"id\":\"1\"}],\"netego_media_items\":[{\"id\":\"2\"}],"
                        + "\"more_available_ad_media\":true,\"status\":\"ok\"}",
                "{\"ad_media_items\":[],\"netego_media_items\":[],"
                        + "\"more_available_ad_media\":false,\"status\":\"ok\"}");
    }

    @Test
    public void objectsBecomeEmptyObjectsAndScalarsStay() {
        check("{\"tray\": [], \"items\": null, \"reels\": {\"123\": {\"items\": [1]}}, \"num_results\": 12}",
                "{\"tray\": [], \"items\": null, \"reels\": {}, \"num_results\": 12}");
    }

    @Test
    public void nestedListsAndChallengesKeepTheirBytes() {
        String challenge = "{\"challenge\":{\"url\":\"/challenge/\",\"items\":[1],\"more_available\":true},"
                + "\"status\":\"fail\",\"message\":\"checkpoint_required\",\"error_type\":\"checkpoint\"}";
        check(challenge, challenge);
        check("{\"metadata\":{\"items\":[5],\"has_more\":true},\"items\":[1]}",
                "{\"metadata\":{\"items\":[5],\"has_more\":true},\"items\":[]}");
    }

    @Test
    public void escapedKeysAreDecoded() {
        check("{\"it\\u0065ms\":[{\"nested\":[\"\\\"}\"]}],\"safe\":{\"items\":[1]},\"status\":\"ok\"}",
                "{\"it\\u0065ms\":[],\"safe\":{\"items\":[1]},\"status\":\"ok\"}");
    }

    @Test
    public void nonObjectBodiesPassUntouched() {
        for (String body : new String[]{" \n{\"status\":\"fail\",\"message\":\"login_required\",\"challenge\":{\"url\":\"/c/\"}}",
                "[1,2]", "{\"data\":{\"items\":[1]},\"extensions\":{\"trace\":\"abc\"}}"}) {
            check(body, body);
        }
        byte[] gzip = {0x1f, (byte) 0x8b, 0x08, 'b', 'i', 'n'};
        for (int chunk : CHUNKS) assertTrue(java.util.Arrays.equals(gzip, run(gzip, chunk, false)));
    }

    @Test
    public void streamedDocumentsAreEachFiltered() {
        check("{\"items\":[1],\"items_with_ads\":[{\"media\":{\"id\":\"x\"}}],\"status\":\"ok\"}\n"
                        + "{\"items\":[2],\"paging_info\":{\"more_available\":true},\"status\":\"ok\"}",
                "{\"items\":[],\"items_with_ads\":[],\"status\":\"ok\"}\n"
                        + "{\"items\":[],\"paging_info\":{\"more_available\":false},\"status\":\"ok\"}");
    }

    @Test
    public void adGraphQlDropsItsDataButKeepsErrors() {
        check("{\"data\":{\"ads\":[1]},\"errors\":[{\"message\":\"kept\"}]}",
                "{\"data\":{},\"errors\":[{\"message\":\"kept\"}]}", true);
    }

    /** Random shapes: whole and chunked runs agree, and the output is still balanced. */
    @Test
    public void randomBodiesGiveTheSameOutputWhateverTheChunks() {
        Random random = new Random(455);
        String[] values = {"[{\"a\":[1,{\"x\":\"\\\\\\\"}\"}]}]", "{\"a\":[1,2]}", "null", "\"unchanged\"", "5"};
        String[] keys = {"items", "feed_items", "tray", "users", "edges", "status", "metadata", "text"};
        for (int i = 0; i < 200; i++) {
            StringBuilder body = new StringBuilder("{\"unicode\":\"été 🦆\"");
            for (int k = 0; k < 4; k++) {
                body.append(",\"").append(keys[random.nextInt(keys.length)]).append("\":")
                        .append(values[random.nextInt(values.length)]);
            }
            body.append(",\"more_available\":").append(random.nextBoolean()).append('}');
            byte[] raw = body.toString().getBytes(StandardCharsets.UTF_8);
            String whole = new String(run(raw, Integer.MAX_VALUE, false), StandardCharsets.UTF_8);
            assertTrue(whole, whole.endsWith("\"more_available\":false}"));
            assertTrue(whole, whole.contains("\"unicode\":\"été 🦆\""));
            for (int chunk : CHUNKS) {
                assertEquals(whole, new String(run(raw, chunk, false), StandardCharsets.UTF_8));
            }
        }
    }
}
