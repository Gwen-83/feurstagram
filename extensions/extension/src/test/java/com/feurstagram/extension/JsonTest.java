package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

public class JsonTest {

    @Test
    public void writesAndReadsBackNestedValues() throws Exception {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("text", "quote \" backslash \\ newline \n tab \t accent é");
        doc.put("yes", true);
        doc.put("count", 42L);
        doc.put("ratio", 0.5);
        doc.put("nothing", null);
        doc.put("list", Arrays.<Object>asList("a", 1L, false));
        doc.put("empty", new LinkedHashMap<String, Object>());
        assertEquals(doc, Json.parse(Json.write(doc)));
    }

    @Test
    public void rejectsMalformedInput() {
        for (String text : new String[]{"", "{", "{\"a\":}", "[1,]", "{\"a\":1} x", "tru", "\"open"}) {
            try {
                Json.parse(text);
                fail("accepted: " + text);
            } catch (Json.ParseException expected) {
                // ok
            }
        }
    }
}
