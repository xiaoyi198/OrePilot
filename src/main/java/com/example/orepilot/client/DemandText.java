package com.example.orepilot.client;

import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;

/** A deliberately small clipboard grammar. Parse the complete list or reject the whole paste. */
final class DemandText {
    static final int MAX_LINES = 64;
    static final int MAX_COUNT = 65536;

    static final class Invalid extends IllegalArgumentException {
        final int entry;

        Invalid(int entry) {
            this.entry = entry;
        }
    }

    private static final Pattern START =
            Pattern.compile("^([0-9]{1,6})(?:\\s*[xX*×]\\s*|\\s+)(.+)$");
    private static final Pattern END =
            Pattern.compile("^(.+?)(?:\\s*[*×]\\s*|\\s+[xX]\\s*|\\s+)([0-9]{1,6})$");
    private static final Pattern TOKEN = Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+");

    static boolean hasQuantityOrList(String raw) {
        return raw.matches(".*[，,；;*×].*")
                || START.matcher(raw).matches()
                || END.matcher(raw).matches()
                || raw.startsWith("<")
                || raw.indexOf('\n') >= 0;
    }

    static boolean validKey(String name) {
        return name != null
                && name.length() <= 192
                && TOKEN.matcher(name).matches()
                && !name.contains("..")
                && !name.contains(":/")
                && !name.endsWith("/");
    }

    static Map<String, Integer> parse(String text, Function<String, String> resolve) {
        if (text == null || text.length() > 16384) throw new Invalid(1);
        String[] entries =
                text.replaceAll("§[0-9a-fk-orA-FK-OR]", "").strip().split("[\\r\\n,，;；]+");
        if (entries.length > MAX_LINES) throw new Invalid(MAX_LINES + 1);
        Map<String, Integer> result = new LinkedHashMap<>();
        int i = 0;
        for (String row : entries) {
            i++;
            String name = row.strip();
            if (name.isBlank()) continue;
            if (name.length() > 256
                    || name.startsWith("/")
                    || name.contains("{")
                    || name.contains("}")) throw new Invalid(i);
            int n = 1;
            var prefix = START.matcher(name);
            var suffix = END.matcher(name);
            if (prefix.matches()) {
                n = Integer.parseInt(prefix.group(1));
                name = prefix.group(2).strip();
            } else if (suffix.matches()) {
                name = suffix.group(1).strip();
                n = Integer.parseInt(suffix.group(2));
            }
            if (name.startsWith("<item:") && name.endsWith(">"))
                name = name.substring(6, name.length() - 1);
            if (name.startsWith("<tag:items:") && name.endsWith(">"))
                name = "#" + name.substring(11, name.length() - 1);
            String id = resolve.apply(name);
            if (!validKey(id)
                    || "minecraft:air".equals(id)
                    || n < 1
                    || n > MAX_COUNT
                    || result.merge(id, n, Integer::sum) > MAX_COUNT) throw new Invalid(i);
        }
        if (result.isEmpty()) throw new Invalid(1);
        return Collections.unmodifiableMap(result);
    }

    private DemandText() {}
}
