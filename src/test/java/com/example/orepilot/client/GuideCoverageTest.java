package com.example.orepilot.client;

import static org.junit.Assert.*;

import com.google.gson.JsonParser;

import org.junit.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class GuideCoverageTest {
    @Test
    public void allNonAirIdsHaveOneDifficultyAndUnobtainableIdsHaveGuidance() {
        var levels =
                JsonParser.parseReader(
                                new InputStreamReader(
                                        Objects.requireNonNull(
                                                getClass()
                                                        .getResourceAsStream(
                                                                "/assets/orepilot/guides/difficulty_1_20_1.json")),
                                        StandardCharsets.UTF_8))
                        .getAsJsonObject();
        Set<String> ids = new HashSet<>(), unavailable = new HashSet<>();
        for (var entry : levels.entrySet())
            for (var v : entry.getValue().getAsJsonArray()) {
                assertTrue(ids.add(v.getAsString()));
                if (entry.getKey().equals("0")) unavailable.add(v.getAsString());
            }
        assertEquals(1254, ids.size());
        assertEquals(109, unavailable.size());
        var hints =
                JsonParser.parseReader(
                                new InputStreamReader(
                                        Objects.requireNonNull(
                                                getClass()
                                                        .getResourceAsStream(
                                                                "/assets/orepilot/guides/vanilla_1_20_1.json")),
                                        StandardCharsets.UTF_8))
                        .getAsJsonArray();
        for (var v : hints) {
            var info = v.getAsJsonObject();
            assertFalse(info.get("zh").getAsString().isBlank());
            assertFalse(info.get("en").getAsString().isBlank());
            for (var value : info.getAsJsonArray("items")) {
                String name = value.getAsString();
                if (name.equals("air")) continue;
                assertTrue(name, ids.contains(name));
                assertEquals(
                        name,
                        unavailable.contains(name),
                        info.get("type").getAsString().equals("unavailable"));
            }
        }
        var methods = ids.stream().map(i -> Acquisition.method("minecraft:" + i)).toList();
        assertEquals(16, Collections.frequency(methods, Acquisition.SHEAR));
        assertEquals(28, Collections.frequency(methods, Acquisition.CONVERT));
        assertEquals(
                63, methods.stream().filter(m -> !m.digging() && m != Acquisition.TIMBER).count());
        // Cobweb is number 64 and uses the existing shears mining mode.
        assertTrue(ids.contains("cobweb"));
    }
}
