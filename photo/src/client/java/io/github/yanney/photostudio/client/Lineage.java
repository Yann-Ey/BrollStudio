package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.feature.ChoiceSpeciesFeatureProvider;
import com.cobblemon.mod.common.api.pokemon.feature.FlagSpeciesFeatureProvider;
import com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeatures;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Species;
import io.github.yanney.photostudio.Game;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Ce qui change l'apparence d'une espèce de Pokémon : son sexe, sa forme, et ce qui lui est propre (motif, fleur, saison…). */
final class Lineage {
    private static final String GENDER = "gender", FORM = "form", ASPECT = "aspect=";
    /** Cobblemon les annonce pour toutes les espèces ; celles qui les ont vraiment les donnent déjà dans leurs formes. */
    private static final Set<String> SHARED = Set.of("mega_evolution", "dynamax_form");

    private Lineage() {}

    /** Pour chaque réglage, ses valeurs et les mots de Cobblemon qu'elles ajoutent. La première, vide, n'ajoute rien. */
    private static Map<String, Map<String, List<String>>> choices(Species s) {
        Map<String, Map<String, List<String>>> all = new LinkedHashMap<>();
        if (s.getPossibleGenders().size() > 1) {
            Map<String, List<String>> values = blank();
            for (Gender g : Gender.values()) if (s.getPossibleGenders().contains(g)) values.put(g.name().toLowerCase(Locale.ROOT), List.of(GENDER + "=" + g.name().toLowerCase(Locale.ROOT)));
            all.put(GENDER, values);
        }
        Set<String> used = new HashSet<>();
        Map<String, List<String>> forms = blank();
        for (FormData form : s.getForms()) {
            if (form.getAspects().isEmpty()) continue;
            used.addAll(form.getAspects());
            forms.put(form.getName().toLowerCase(Locale.ROOT), form.getAspects().stream().map(ASPECT::concat).toList());
        }
        if (forms.size() > 1) all.put(FORM, forms);
        for (var feature : SpeciesFeatures.getFeaturesFor(s)) {
            if (feature instanceof ChoiceSpeciesFeatureProvider c && c.getKeys().stream().anyMatch(SHARED::contains)) continue;
            if (feature instanceof ChoiceSpeciesFeatureProvider c && !c.getKeys().isEmpty()) {
                List<String> names = new ArrayList<>(c.getChoices()), aspects = c.getAllAspects();
                Map<String, List<String>> values = blank();
                for (int i = 0; i < Math.min(names.size(), aspects.size()); i++) if (!used.contains(aspects.get(i))) values.put(names.get(i), List.of(ASPECT + aspects.get(i)));
                if (values.size() > 1) all.put(c.getKeys().getFirst(), values);
            } else if (feature instanceof FlagSpeciesFeatureProvider flag && !flag.getKeys().isEmpty() && !used.contains(flag.getKeys().getFirst())) {
                String key = flag.getKeys().getFirst();
                Map<String, List<String>> values = blank();
                values.put("true", List.of(ASPECT + key));
                all.put(key, values);
            }
        }
        return all;
    }

    private static Map<String, List<String>> blank() {
        Map<String, List<String>> values = new LinkedHashMap<>();
        values.put("", List.of());
        return values;
    }

    private static List<String> words(String subject) {
        return new ArrayList<>(List.of(subject.trim().split(" +")));
    }

    private static Species species(List<String> words) {
        return PokemonSpecies.getByName(words.getFirst().toLowerCase(Locale.ROOT).replaceFirst("^cobblemon:", ""));
    }

    static List<Game.Trait> traits(String subject) {
        List<String> words = words(subject);
        Species s = species(words);
        List<Game.Trait> all = new ArrayList<>();
        if (s == null) return all;
        choices(s).forEach((name, values) -> {
            String now = "";
            int most = 0;
            // Une forme peut demander deux mots dont l'un suffit à une autre : la plus précise l'emporte.
            for (var v : values.entrySet()) if (v.getValue().size() > most && words.containsAll(v.getValue())) {
                now = v.getKey();
                most = v.getValue().size();
            }
            all.add(new Game.Trait(name, now, List.copyOf(values.keySet())));
        });
        return all;
    }

    static String with(String subject, String name, String value) {
        List<String> words = words(subject);
        Species s = species(words);
        var values = s == null ? null : choices(s).get(name);
        if (values == null) return subject;
        values.values().forEach(words::removeAll);
        words.addAll(values.getOrDefault(value, List.of()));
        return String.join(" ", words);
    }

    /** Ce qu'il faut à Cobblemon pour dessiner le portrait. */
    static Set<String> aspects(String subject) {
        Set<String> all = new HashSet<>();
        for (String w : words(subject)) {
            if (w.equals("shiny")) all.add(w);
            else if (w.startsWith(ASPECT)) all.add(w.substring(ASPECT.length()));
            else if (w.startsWith(GENDER + "=")) all.add(w.substring(GENDER.length() + 1));
        }
        return all;
    }
}
