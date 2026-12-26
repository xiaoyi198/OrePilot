package com.example.orepilot.client;

import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

public class LanguageTest {
    private JsonObject read(String lang) throws IOException {
        try (var input =
                getClass().getResourceAsStream("/assets/orepilot/lang/" + lang + ".json")) {
            assertNotNull(input);
            return JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        }
    }

    private static List<String> args(String format) {
        return Pattern.compile("%(?:\\d+\\$)?[sd]")
                .matcher(format)
                .results()
                .map(m -> m.group())
                .sorted()
                .toList();
    }

    @Test
    public void chineseAndEnglishHaveTheSameKeysAndParameters() throws IOException {
        var cn = read("zh_cn");
        var en = read("en_us");
        assertEquals(en.keySet(), cn.keySet());
        for (String key : cn.keySet()) {
            String text = cn.get(key).getAsString();
            assertFalse(key, text.contains("\uFFFD"));
            assertEquals(key, args(text), args(en.get(key).getAsString()));
        }
    }
}
