package io.github.yanney.photostudio.model;

import java.util.List;

/** Raccourcit des noms pour les petits boutons. */
public final class Names {
    private Names() {}

    /** Enlève les premiers et les derniers mots que tous les noms partagent. */
    public static String bare(String name, List<String> all) {
        String[] words = name.split(" ");
        int start = 0, end = 0;
        while (start < words.length - 1 && shared(all, words[start], start, true)) start++;
        while (end < words.length - 1 - start && shared(all, words[words.length - 1 - end], end, false)) end++;
        String s = String.join(" ", List.of(words).subList(start, words.length - end));
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static boolean shared(List<String> all, String word, int at, boolean fromStart) {
        for (String other : all) {
            String[] w = other.split(" ");
            if (w.length <= at + 1 || !w[fromStart ? at : w.length - 1 - at].equals(word)) return false;
        }
        return all.size() > 1;
    }
}
