package io.github.yanney.photostudio.model;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Raccourcit et compare des noms. */
public final class Names {
    private Names() {}

    /** Sans accents ni majuscules : « Évoli » se trouve en tapant « evoli ». */
    public static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /** Vrai si ce nom est écrit en entier dans cette phrase : « Mew » n'est pas dans « Shiny Mewtwo ». */
    public static boolean holds(String phrase, String name) {
        String wanted = plain(name).strip();
        return !wanted.isEmpty() && (" " + plain(phrase).strip() + " ").contains(" " + wanted + " ");
    }

    /** Ce que désigne le plus long de ces noms écrits en entier dans la phrase, vide s'il n'y en a aucun. @param known les noms passés par {@link #plain} */
    public static String within(String phrase, Map<String, String> known) {
        String[] words = plain(phrase).strip().split(" +");
        for (int many = words.length; many > 0; many--) for (int from = 0; from + many <= words.length; from++) {
            String found = known.get(String.join(" ", List.of(words).subList(from, from + many)));
            if (found != null) return found;
        }
        return "";
    }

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
