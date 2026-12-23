package io.github.yanney.photostudio.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.yanney.photostudio.math.Vec;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Une partie filmée par Flashback, et ses temps forts : ceux que le mod B-roll a notés en jouant, puis les repères posés à la main.
 * Le fichier du replay n'est que lu.
 * @param id      son numéro, le même pour ses copies
 * @param title   le nom donné dans Flashback, sinon celui du monde ; vide si on ne sait pas
 * @param profile le profil où elle est rangée, vide pour celui-ci
 * @param mods    les mods présents pendant la partie, et leur version
 * @param content pour chaque registre du jeu, les mods qui y avaient ajouté quelque chose
 */
public record Reel(Path file, String id, String title, String profile, LocalDateTime when, int ticks, List<Highlight> highlights, Map<String, String> mods, Map<String, Set<String>> content) {
    /** Où Flashback range les parties d'un profil, et où le mod B-roll note ce qui s'y passe. */
    static final String REPLAYS = "flashback/replays", JOURNALS = "brollstudio/replays";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH_mm_ss");
    /** Le nom que Flashback donne à une partie sans nom. */
    private static final String UNNAMED = "Unnamed";
    /** Le rouge des passages à couper du mod B-roll, et un repère que Flashback pose tout seul. */
    private static final int CUT = 0xD22C36;
    private static final String TRAVEL = "Changed Dimension";
    /** Le repère et sa note sont écrits à quelques ticks l'un de l'autre. */
    private static final int SAME = 6;

    /** Ce que le jeu d'aujourd'hui sait relire, écrit comme pour une partie. */
    public record Installed(Map<String, String> mods, Map<String, Set<String>> content) {}

    public enum State {
        /** Tout y est. */
        READY,
        /** Un mod a changé de version : la partie s'ouvre sans doute, un objet peut en remplacer un autre. */
        RISKY,
        /** Le jeu ne saurait pas la relire. */
        WRONG
    }

    /** @param mods ceux qui posent problème, avec leur version quand c'est elle */
    public record Check(State state, List<String> mods) {}

    /** Peut-on l'ouvrir dans ce profil ? */
    public Check check(Installed now) {
        Set<String> lost = new TreeSet<>(), changed = new TreeSet<>();
        for (var e : content.entrySet()) {
            for (String mod : e.getValue()) if (!now.content.getOrDefault(e.getKey(), Set.of()).contains(mod)) lost.add(mod);
            for (String mod : e.getValue()) if (mods.containsKey(mod) && now.mods.containsKey(mod) && !mods.get(mod).equals(now.mods.get(mod))) changed.add(mod);
        }
        // Un autre Minecraft ou un autre Cobblemon n'écrit pas les mêmes choses dans un replay.
        for (String mod : List.of("minecraft", "cobblemon")) {
            if (mods.containsKey(mod) && now.mods.containsKey(mod) && !mods.get(mod).equals(now.mods.get(mod))) return new Check(State.WRONG, List.of(mod + " " + mods.get(mod).replaceFirst("\\+.*", "")));
        }
        // Un mod présent mais plus vieux ou plus récent, à qui il manque une sorte de contenu : c'est sa version qui gêne.
        if (!lost.isEmpty()) return new Check(State.WRONG, lost.stream().map(m -> now.mods.containsKey(m) && mods.containsKey(m) ? m + " " + mods.get(m) : m).toList());
        return new Check(changed.isEmpty() ? State.READY : State.RISKY, List.copyOf(changed));
    }

    /** Le numéro d'un de ses temps forts : il nomme sa scène et sa petite image. */
    public String key(Highlight h) {
        return id + "-" + h.tick();
    }

    // Lecture

    /** Les parties d'un profil qui ont au moins un temps fort. @param known celles déjà lues, reprises si leur fichier n'a pas changé */
    public static Map<String, Reel> read(Path profile, String name, Map<String, Reel> known) {
        Map<String, Reel> all = new LinkedHashMap<>();
        try (Stream<Path> files = Files.list(profile.resolve(REPLAYS))) {
            for (Path file : files.filter(f -> f.getFileName().toString().endsWith(".zip")).toList()) {
                // La date et la taille du fichier font partie de la clé : un repère ajouté dans Flashback le réécrit.
                String key = file + "|" + Files.size(file) + "|" + Files.getLastModifiedTime(file).toMillis();
                all.put(key, known.containsKey(key) ? known.get(key) : read(file, profile.resolve(JOURNALS), name));
            }
        } catch (IOException e) {
            // Pas de partie filmée dans ce profil, ou un fichier parti pendant qu'on regardait.
        }
        return all;
    }

    /** @return une partie sans temps fort si le fichier est illisible : inutile de le relire à chaque fois */
    static Reel read(Path file, Path journals, String profile) {
        JsonObject meta = meta(file);
        String id = text(meta, "uuid"), title = text(meta, "name");
        // Le numéro sert de nom de fichier.
        if (!id.matches("[0-9a-fA-F-]{8,64}")) id = "";
        if (title.isBlank() || title.equals(UNNAMED)) title = text(meta, "world_name");
        int ticks = number(meta, "total_ticks", 0);
        Map<String, String> mods = new LinkedHashMap<>();
        for (var e : object(meta, "modVersions").entrySet()) if (e.getValue().isJsonPrimitive()) mods.put(e.getKey(), e.getValue().getAsString());
        if (!text(meta, "version_string").isEmpty()) mods.putIfAbsent("minecraft", text(meta, "version_string"));
        Map<String, Set<String>> content = content(meta);
        List<Highlight> found = id.isEmpty() ? List.of() : highlights(journals.resolve(id + ".jsonl"), object(meta, "markers"), ticks);
        return new Reel(file, id, title.strip(), profile, when(file), ticks, found, mods, content);
    }

    /** Ce que Flashback a noté sur la partie, vide si le fichier est illisible. */
    private static JsonObject meta(Path file) {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry entry = zip.getEntry("metadata.json");
            if (entry != null) try (InputStream in = zip.getInputStream(entry)) {
                return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            }
        } catch (IOException | RuntimeException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Partie illisible : " + file, e);
        }
        return new JsonObject();
    }

    /** Pour chaque registre du jeu, les mods qui y avaient ajouté quelque chose pendant cette partie. */
    public static Map<String, Set<String>> content(Path replay) {
        return content(meta(replay));
    }

    private static Map<String, Set<String>> content(JsonObject meta) {
        Map<String, Set<String>> all = new LinkedHashMap<>();
        for (var e : object(meta, "customNamespacesForRegistries").entrySet()) {
            Set<String> names = new LinkedHashSet<>();
            if (e.getValue().isJsonArray()) for (JsonElement n : e.getValue().getAsJsonArray()) if (n.isJsonPrimitive()) names.add(n.getAsString());
            all.put(e.getKey(), names);
        }
        return all;
    }

    private static LocalDateTime when(Path file) {
        String name = file.getFileName().toString();
        try {
            if (name.length() >= 19) return LocalDateTime.parse(name.substring(0, 19), STAMP);
        } catch (DateTimeParseException e) {
            // Renommée : la date du fichier fera l'affaire.
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(file.toFile().lastModified()), ZoneId.systemDefault());
    }

    /** Un temps fort noté par le mod B-roll. */
    private record Note(Highlight.Kind kind, String name, int tick, int from, int to) {
        boolean near(int other) {
            return Math.abs(tick - other) <= SAME || from >= 0 && (Math.abs(from - other) <= SAME || Math.abs(to - other) <= SAME);
        }
    }

    private static List<Highlight> highlights(Path journal, JsonObject markers, int ticks) {
        List<Note> notes = new ArrayList<>();
        List<Highlight.Glance> glances = new ArrayList<>();
        List<Highlight.Round> rounds = new ArrayList<>();
        try (Stream<String> lines = Files.lines(journal)) {
            for (String line : (Iterable<String>) lines::iterator) note(line, notes, glances, rounds);
        } catch (IOException | java.io.UncheckedIOException e) {
            // Filmée sans le mod B-roll : restent les repères.
        }
        List<Highlight> all = new ArrayList<>();
        for (Note n : notes) if (n.kind != null) all.add(Highlight.of(n.kind, n.name, n.tick, n.from, n.to, glances, rounds, ticks));
        for (var e : markers.entrySet()) {
            if (!e.getValue().isJsonObject() || !e.getKey().matches("\\d{1,9}")) continue;
            int tick = Integer.parseInt(e.getKey());
            String name = text(e.getValue().getAsJsonObject(), "description");
            // Ceux du mod B-roll sont déjà là, et un passage à couper resté ouvert n'est pas un souvenir.
            if (name.equals(TRAVEL) || name.startsWith("Advancement: ") || notes.stream().anyMatch(n -> n.near(tick))) continue;
            if (!notes.isEmpty() && number(e.getValue().getAsJsonObject(), "colour", 0) == CUT) continue;
            all.add(Highlight.of(Highlight.Kind.MARK, name, tick, -1, -1, glances, rounds, ticks));
        }
        all.sort(Comparator.comparingInt(Highlight::tick));
        return List.copyOf(all);
    }

    private static void note(String line, List<Note> notes, List<Highlight.Glance> glances, List<Highlight.Round> rounds) {
        // L'heure de chaque tick ne sert qu'au montage : la moitié des lignes n'a pas à être lue.
        if (line.startsWith("{\"t\"")) return;
        try {
            JsonObject o = JsonParser.parseString(line).getAsJsonObject();
            if (o.has("s")) {
                JsonObject s = o.getAsJsonObject("s");
                glances.add(new Highlight.Glance(number(s, "tick", 0), vec(s, "eye"), vec(s, "other")));
            } else if (o.has("m")) {
                JsonObject m = o.getAsJsonObject("m");
                notes.add(new Note(Highlight.Kind.of(text(m, "kind")), text(m, "name"), number(m, "tick", 0), number(m, "from", -1), number(m, "to", -1)));
            } else if (o.has("b")) {
                JsonObject b = o.getAsJsonObject("b");
                Vec foe = null;
                boolean friend = false;
                List<Vec> team = new ArrayList<>();
                JsonArray bodies = b.has("bodies") ? b.getAsJsonArray("bodies") : new JsonArray();
                for (JsonElement e : bodies) {
                    JsonObject body = e.getAsJsonObject();
                    Vec at = vec(object(body, "at"), "eye");
                    if (at == null) continue;
                    team.add(at);
                    if (body.has("ally") && body.get("ally").getAsBoolean()) friend = true;
                    else if (foe == null) foe = at;
                }
                rounds.add(new Highlight.Round(number(b, "tick", 0), foe, friend && foe != null, List.copyOf(team)));
            }
        } catch (RuntimeException e) {
            // Une ligne coupée par un arrêt du jeu.
        }
    }

    private static Vec vec(JsonObject from, String key) {
        if (!from.has(key) || !from.get(key).isJsonObject()) return null;
        JsonObject o = from.getAsJsonObject(key);
        return new Vec(o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble());
    }

    private static JsonObject object(JsonObject from, String key) {
        return from.has(key) && from.get(key).isJsonObject() ? from.getAsJsonObject(key) : new JsonObject();
    }

    private static String text(JsonObject from, String key) {
        return from.has(key) && from.get(key).isJsonPrimitive() ? from.get(key).getAsString() : "";
    }

    private static int number(JsonObject from, String key, int other) {
        try {
            return from.has(key) ? from.get(key).getAsInt() : other;
        } catch (RuntimeException e) {
            return other;
        }
    }
}
