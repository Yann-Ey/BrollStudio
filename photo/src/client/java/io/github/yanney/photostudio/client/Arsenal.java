package io.github.yanney.photostudio.client;

import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Strike;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Les attaques et les effets de Cobblemon : leur déroulé, leur nom et leur image. */
final class Arsenal {
    private static final String MOD = "cobblemon", FOLDER = "action_effects", JSON = ".json";
    /** Le déroulé des attaques sans effet propre : une animation, puis un impact de la couleur du type. */
    private static final String PLAIN = "generic_move";
    /** Ils ne servent qu'au jeu, ou ne montrent rien par eux-mêmes. */
    private static final Set<String> HIDDEN = Set.of(PLAIN, "physical_normal", "oldscratch", "generic_damage", "furfrou_trim", "npc_heal_player_pokemon");
    /** La couleur de ceux qui ne sont pas des attaques. */
    private static final Map<String, String> COLORS = Map.ofEntries(Map.entry("burn", "fire"), Map.entry("poison", "poison"), Map.entry("poisonbadly", "poison"), Map.entry("paralysis", "electric"),
            Map.entry("sleep", "psychic"), Map.entry("confused", "psychic"), Map.entry("attract", "fairy"), Map.entry("boost", "fighting"), Map.entry("unboost", "ghost"),
            Map.entry("damage_firespin", "fire"), Map.entry("damage_infestation", "bug"), Map.entry("damage_leechseed", "grass"), Map.entry("activate_powder", "fire"), Map.entry("start_alphaboost", "dragon"));

    private Map<String, JsonObject> files = Map.of();
    private final Map<String, Strike> read = new HashMap<>();

    /** Un autre monde peut avoir d'autres attaques. */
    void clear() {
        files = Map.of();
        read.clear();
    }

    private Map<String, JsonObject> files() {
        if (!files.isEmpty()) return files;
        Map<String, JsonObject> all = new HashMap<>();
        // Ces fichiers restent chez le serveur. Chez soi on les lit avec ceux des packs ajoutés ; ailleurs, il reste ceux du mod.
        var server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.getResourceManager().listResources(FOLDER, id -> id.getPath().endsWith(JSON)).forEach((id, file) -> read(all, id.getPath(), file::openAsReader));
        if (all.isEmpty()) FabricLoader.getInstance().getModContainer(MOD).flatMap(mod -> mod.findPath("data/" + MOD + "/" + FOLDER)).ifPresent(root -> {
            try (var paths = Files.walk(root)) {
                for (Path p : paths.toList()) if (p.toString().endsWith(JSON)) read(all, p.toString().replace('\\', '/'), () -> Files.newBufferedReader(p));
            } catch (IOException e) {
                System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Attaques introuvables", e);
            }
        });
        return files = all;
    }

    private interface Opening {
        Reader open() throws IOException;
    }

    private static void read(Map<String, JsonObject> all, String path, Opening file) {
        try (Reader in = file.open()) {
            if (JsonParser.parseReader(in) instanceof JsonObject o) all.put(path.substring(path.lastIndexOf('/') + 1, path.length() - JSON.length()), o);
        } catch (IOException | JsonParseException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Attaque illisible : " + path, e);
        }
    }

    /** @param species celui qui la lance : quelques-uns ont leur propre version. @return {@code null} si elle n'existe pas */
    Strike strike(String name, String species) {
        return read.computeIfAbsent(name + "|" + species, k -> {
            boolean plain = name.startsWith(Figure.IMPACT);
            JsonObject json = files().get(plain ? PLAIN : name + "_" + species);
            if (json == null) json = files().get(name);
            if (json == null) return null;
            MoveTemplate move = plain ? null : Moves.getByName(name);
            return Strike.read(json, Map.of("q.move.name", name, "q.move.type", type(name), "q.move.damage_category", move == null ? "physical" : move.getDamageCategory().getName().toLowerCase(Locale.ROOT)));
        });
    }

    /** Toutes celles qu'on peut choisir : les attaques qui ont leur propre effet, un impact par type, puis le reste. */
    List<String> names() {
        List<String> all = new ArrayList<>();
        for (String name : files().keySet()) if (!HIDDEN.contains(name) && !special(name)) all.add(name);
        for (ElementalType t : ElementalTypes.all()) if (files().containsKey(PLAIN)) all.add(Figure.IMPACT + t.getShowdownId());
        all.sort(Comparator.comparingInt(Arsenal::rank).thenComparing(this::title, Collator.getInstance(Locale.FRENCH)));
        return all;
    }

    private static int rank(String name) {
        return name.startsWith(Figure.IMPACT) ? 1 : Moves.getByName(name) != null ? 0 : 2;
    }

    /** « pyroball_cinderace » : la version d'une seule espèce, prise d'elle-même quand c'est elle qui attaque. */
    private boolean special(String name) {
        int cut = name.lastIndexOf('_');
        return cut > 0 && files().containsKey(name.substring(0, cut)) && Lineage.species(name.substring(cut + 1)) != null;
    }

    String title(String name) {
        String own = "photostudio.attack." + name, move = "cobblemon.move." + name;
        if (name.startsWith(Figure.IMPACT)) return I18n.get("photostudio.attack.impact", typeName(type(name)));
        return I18n.exists(own) ? I18n.get(own) : I18n.exists(move) ? I18n.get(move) : name.replace('_', ' ');
    }

    /** Le type d'une attaque, écrit comme dans les fichiers du mod : {@code fire}, {@code water}… */
    private static String type(String name) {
        if (name.startsWith(Figure.IMPACT)) return name.substring(Figure.IMPACT.length());
        MoveTemplate move = Moves.getByName(name);
        return move == null ? COLORS.getOrDefault(name, "normal") : move.getElementalType().getShowdownId();
    }

    private static String typeName(String type) {
        ElementalType t = ElementalTypes.get(type);
        return t == null ? type : t.getDisplayName().getString();
    }

    ItemStack icon(String name) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(MOD, type(name) + "_gem")));
    }

    /** Pour la recherche : le type, et toutes les attaques qui n'ont que cet impact-là. */
    String keywords(String name) {
        String type = type(name);
        StringBuilder words = new StringBuilder(typeName(type));
        if (name.startsWith(Figure.IMPACT)) for (MoveTemplate m : Moves.all()) {
            if (m.getElementalType().getShowdownId().equals(type) && !files().containsKey(m.getName())) words.append(' ').append(m.getDisplayName().getString());
        }
        return words.toString();
    }
}
