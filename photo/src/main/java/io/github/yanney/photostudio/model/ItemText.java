package io.github.yanney.photostudio.model;

import java.util.LinkedHashMap;
import java.util.Map;

/** Un objet écrit comme dans /give : {@code diamond_helmet[trim={…},unbreakable={}]}. Change une donnée sans toucher aux autres. */
public final class ItemText {
    private final String id;
    private final Map<String, String> data = new LinkedHashMap<>();

    public ItemText(String text) {
        String t = text.trim();
        int open = t.indexOf('[');
        id = (open < 0 ? t : t.substring(0, open)).trim();
        if (open < 0) return;
        int end = t.endsWith("]") ? t.length() - 1 : t.length();
        int from = open + 1, depth = 0;
        char quote = 0;
        for (int i = from; i <= end; i++) {
            char c = i < end ? t.charAt(i) : ',';
            if (i < end && quote != 0) {
                if (c == '\\') i++;
                else if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') quote = c;
            else if (c == '{' || c == '[' || c == '(') depth++;
            else if (c == '}' || c == ']' || c == ')') depth--;
            else if (c == ',' && (depth <= 0 || i == end)) {
                put(t.substring(Math.min(from, end), Math.min(i, end)));
                from = i + 1;
            }
        }
        if (from < end) put(t.substring(from, end));
    }

    private void put(String entry) {
        int cut = entry.indexOf('=');
        if (cut > 0) data.put(name(entry.substring(0, cut)), entry.substring(cut + 1).trim());
        else if (!entry.isBlank()) data.put(entry.trim(), null);
    }

    private static String name(String key) {
        return key.trim().replaceFirst("^minecraft:", "");
    }

    public String id() {
        return id;
    }

    /** @return vide si l'objet n'a pas cette donnée */
    public String get(String key) {
        String v = data.get(key);
        return v == null ? "" : v;
    }

    /** @param value vide pour enlever la donnée */
    public ItemText with(String key, String value) {
        ItemText t = new ItemText(toString());
        if (value.isEmpty()) t.data.remove(key);
        else t.data.put(key, value);
        return t;
    }

    @Override
    public String toString() {
        if (data.isEmpty()) return id;
        StringBuilder s = new StringBuilder(id).append('[');
        data.forEach((k, v) -> {
            if (s.charAt(s.length() - 1) != '[') s.append(',');
            s.append(k);
            if (v != null) s.append('=').append(v);
        });
        return s.append(']').toString();
    }
}
