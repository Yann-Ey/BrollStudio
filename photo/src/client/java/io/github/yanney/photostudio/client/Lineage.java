package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.aspect.AspectProvider;
import com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeatures;
import com.cobblemon.mod.common.api.properties.CustomPokemonPropertyType;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import io.github.yanney.photostudio.Game;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collection;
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

    private static final int GROWN = 50;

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
        for (Look look : looks(s)) {
            if (look.keys.stream().anyMatch(SHARED::contains)) continue;
            Map<String, List<String>> values = blank();
            look.values.forEach((value, aspects) -> {
                if (!used.containsAll(aspects)) values.put(value, aspects.stream().map(ASPECT::concat).toList());
            });
            if (values.size() > 1) all.put(look.keys.getFirst(), values);
        }
        return all;
    }

    /** Un réglage propre à l'espèce : ses noms, ce que chaque valeur ajoute à l'apparence, et si Cobblemon le tire au sort. */
    private record Look(List<String> keys, Map<String, Set<String>> values, AspectProvider aspects, boolean drawn) {}

    /** Par les interfaces de Cobblemon : les classes derrière, et leurs méthodes, changent entre 1.7.3 et 1.8.4. */
    private static List<Look> looks(Species s) {
        List<Look> all = new ArrayList<>();
        for (Object feature : SpeciesFeatures.getFeaturesFor(s)) {
            if (!(feature instanceof AspectProvider aspects) || !(feature instanceof CustomPokemonPropertyType<?> property)) continue;
            List<String> keys = new ArrayList<>();
            property.getKeys().forEach(keys::add);
            Map<String, Set<String>> values = new LinkedHashMap<>();
            for (String value : property.examples()) {
                var said = property.fromString(value);
                if (said == null) continue;
                PokemonProperties alone = new PokemonProperties();
                alone.setCustomProperties(new ArrayList<>(List.of(said)));
                Set<String> added = aspects.provide(alone);
                if (!added.isEmpty()) values.put(value, added);
            }
            if (!keys.isEmpty() && !values.isEmpty()) all.add(new Look(keys, values, aspects, drawn(feature)));
        }
        return all;
    }

    private static boolean drawn(Object feature) {
        try {
            return "random".equals(feature.getClass().getMethod("getDefault").invoke(feature));
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** Remplit ce que le texte ne dit pas et que Cobblemon tirerait au sort : une scène rouverte montrerait un autre Pokémon. */
    static void settle(PokemonProperties wanted, Species s) {
        if (wanted.getScaleModifier() == null) wanted.setScaleModifier(1f);
        if (wanted.getShiny() == null) wanted.setShiny(false);
        // Depuis Cobblemon 1.8, un Pokémon des premiers niveaux est dessiné plus petit.
        if (wanted.getLevel() == null) wanted.setLevel(GROWN);
        if (wanted.getGender() == null) for (Gender g : Gender.values()) if (s.getPossibleGenders().contains(g)) {
            wanted.setGender(g);
            break;
        }
    }

    /**
     * Ce que Cobblemon a choisi à la place du texte n'a rien à faire sur le Pokémon : ni un motif tiré au sort, ni la valeur
     * habituelle d'un réglage que le texte donne par « aspect= ».
     */
    static void settle(Pokemon pokemon, PokemonProperties wanted) {
        Collection<String> forced = pokemon.getForcedAspects();
        for (Look look : looks(pokemon.getSpecies())) {
            boolean named = !look.aspects.provide(wanted).isEmpty();
            if (!named && (look.drawn || look.values.values().stream().anyMatch(forced::containsAll))) pokemon.getFeatures().removeIf(f -> look.keys.contains(f.getName()));
        }
        pokemon.updateAspects();
    }

    private static Map<String, List<String>> blank() {
        Map<String, List<String>> values = new LinkedHashMap<>();
        values.put("", List.of());
        return values;
    }

    private static List<String> words(String subject) {
        return new ArrayList<>(List.of(subject.trim().split(" +")));
    }

    /** L'espèce de « pikachu shiny » ou de « autremod:nom » ; null quand le jeu ne la connaît pas, même si le nom est impossible. */
    static Species species(String subject) {
        String name = words(subject).getFirst().toLowerCase(Locale.ROOT);
        ResourceLocation id = ResourceLocation.tryParse(name.contains(":") ? name : "cobblemon:" + name);
        return id == null ? null : PokemonSpecies.getByIdentifier(id);
    }

    /** Le nom court des espèces de Cobblemon, le nom complet de celles qu'un autre mod ajoute. */
    static String name(ResourceLocation id) {
        return id.getNamespace().equals("cobblemon") ? id.getPath() : id.toString();
    }

    /** L'inverse : « great_ball » est de Cobblemon. Un nom impossible ne désigne rien. */
    static ResourceLocation id(String name) {
        ResourceLocation id = ResourceLocation.tryParse(name.contains(":") ? name : "cobblemon:" + name);
        return id == null ? ResourceLocation.withDefaultNamespace("air") : id;
    }

    /** Le nom de l'espèce dans la langue du jeu, ou son nom de code si ce jeu ne la connaît pas. */
    static String title(ResourceLocation id) {
        Species s = PokemonSpecies.getByIdentifier(id);
        return s == null ? id.getPath() : s.getTranslatedName().getString();
    }

    static List<Game.Trait> traits(String subject) {
        List<String> words = words(subject);
        Species s = species(subject);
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
        Species s = species(subject);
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
