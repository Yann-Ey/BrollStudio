package io.github.yanney.brollstudio.film;

import io.github.yanney.brollstudio.moment.Kind;
import io.github.yanney.brollstudio.moment.Plan;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** Réglages gardés d'une partie à l'autre dans {@code brollstudio/reglages.json}. */
public final class Settings {
    /** Pour YouTube, pour un téléphone tenu debout, ou les deux. */
    public enum Format {
        WIDE, TALL, BOTH;

        public boolean wide() {
            return this != TALL;
        }

        public boolean tall() {
            return this != WIDE;
        }
    }

    /** 1 : plans de six secondes. Un fichier plus ancien n'a pas ce numéro. */
    private static final int VERSION = 1;
    private int version;
    public int height = 1080;
    public int fps = 60;
    /** Une image clé à chaque image : le fichier est plus lourd mais Premiere le lit sans saccade. */
    public boolean editing = true;
    public boolean sounds = true;
    public boolean lockAmbience = true;
    public boolean showSelf = true;
    public boolean hideWild = true;
    /** Le pseudo au-dessus de la tête des acteurs. */
    public boolean showNames = false;
    public String move = "orbit";
    public double seconds = 5, speed = 1, distance = 1;
    public String role = "player";
    public String ffmpeg = "";
    /** Moments que l'on ne veut pas voir marqués. */
    public Set<Kind> muted = new HashSet<>();
    /** Préparer un plan extérieur dans Flashback pour les grands moments. */
    public boolean outside = true;
    /** Les préréglages de caméra, et ceux que prend chaque type de moment. */
    public List<Plan> plans = Plan.originals();
    public Map<Kind, List<String>> shots = new EnumMap<>(Kind.class);
    /** Flashback enregistre chaque partie du début à la fin, sans qu'on y pense. */
    public boolean autoRecord = true;
    /** Au menu principal, quand personne n'est là, préparer les petites vidéos des parties qui viennent d'être jouées, pour le tri. */
    public boolean autoExport = true;
    /** Ce que donne « Exporter les oui ». */
    public Format format = Format.WIDE;
    /** Garder le son du jeu dans les plans exportés par Claude. */
    public boolean replaySound = false;
    /** Le shader mis le temps d'exporter en 4K. Vide : celui du jeu. {@code null}, tant que rien n'est choisi : Complementary s'il est là. */
    public String exportShader;
    /** Le shader du joueur, à remettre après l'export même si le jeu s'est fermé entre-temps. {@code null} : rien à remettre. */
    public String shaderBefore;
    /** Laisser Claude conduire Flashback depuis cet ordinateur. */
    public boolean link = false;
    /** Une plateforme agrandie est marquée tous les tant de blocs, après 9, 25 et 50. */
    public int platformEvery = 100;

    public int width() {
        return Math.round(height * 16f / 9 / 2) * 2;
    }

    public static Settings load(Path file) {
        if (Files.notExists(file)) return new Settings();
        try {
            Settings s = Json.GSON.fromJson(Files.readString(file), Settings.class);
            if (s != null) return s.updated().clean();
        } catch (IOException | RuntimeException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Réglages illisibles, gardés à côté : " + file, e);
        }
        try {
            // Une virgule oubliée à la main ne doit pas effacer tous les préréglages à la prochaine sauvegarde.
            Files.move(file, file.resolveSibling("reglages-illisibles.json"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            // On repart quand même des réglages d'origine.
        }
        return new Settings();
    }

    /** @param packs les shaders installés. @return celui à mettre pour exporter, vide pour garder celui du jeu */
    public String exportShader(List<String> packs) {
        if (exportShader != null) return packs.contains(exportShader) ? exportShader : "";
        return packs.stream().filter(p -> p.toLowerCase(Locale.ROOT).contains("complementary")).max(Comparator.comparing(Settings::version, Arrays::compare)).orElse("");
    }

    /** Les nombres d'un nom de fichier : 5.10 est plus récent que 5.4. */
    private static int[] version(String name) {
        return Pattern.compile("\\d{1,6}").matcher(name).results().mapToInt(m -> Integer.parseInt(m.group())).toArray();
    }

    /** Des réglages d'une version précédente : ce que le joueur n'avait pas changé suit les nouveaux réglages d'origine. */
    private Settings updated() {
        if (version < 1 && plans != null) {
            for (Plan p : plans) if (p != null && p.id != null) p.shorten();
            // Ces deux touches gardent leur long passage, que « Suivi » ne donne plus.
            if (shots != null) for (Kind k : List.of(Kind.MOMENT, Kind.KEEP)) if (shots.get(k) != null) shots.put(k, new ArrayList<>(shots.get(k).stream().map(id -> "follow".equals(id) ? "long" : id).toList()));
        }
        version = VERSION;
        return this;
    }

    public Settings clean() {
        height = Math.clamp(height, 240, 4320) / 2 * 2;
        fps = Math.clamp(fps, 10, 240);
        seconds = Math.clamp(seconds, .5, 60);
        speed = Math.clamp(speed, .05, 4);
        distance = Math.clamp(distance, .3, 5);
        platformEvery = Math.clamp(platformEvery, 50, 1000);
        if (format == null) format = Format.WIDE;
        muted = muted == null ? new HashSet<>() : new HashSet<>(muted);
        muted.remove(null);
        plans = plans == null ? new ArrayList<>() : new ArrayList<>(plans);
        plans.removeIf(p -> p == null || p.id == null || p.id.isBlank());
        plans.forEach(Plan::clean);
        for (Plan p : Plan.originals()) if (plan(p.id) == null) plans.add(p);
        Map<Kind, List<String>> known = new EnumMap<>(Kind.class);
        if (shots != null) shots.forEach((k, ids) -> {
            if (k != null && ids != null) known.put(k, new ArrayList<>(ids.stream().filter(id -> plan(id) != null).limit(2).toList()));
        });
        shots = known;
        return this;
    }

    public Plan plan(String id) {
        return plans.stream().filter(p -> p.id.equals(id)).findFirst().orElse(null);
    }

    /** Un nom vide ou déjà pris est ignoré. Les moments qui prennent ce plan le gardent. */
    public void rename(Plan p, String name) {
        if (name.isEmpty() || plan(name) != null) return;
        shots.values().forEach(ids -> ids.replaceAll(id -> id.equals(p.id) ? name : id));
        p.id = name;
    }

    public String freeName(String base) {
        int n = 1;
        while (plan(base + " " + n) != null) n++;
        return base + " " + n;
    }

    /** Les plans d'un type de moment : ceux du joueur, ou ceux d'origine. */
    public List<Plan> plans(Kind kind) {
        return shots.getOrDefault(kind, kind.plans).stream().map(this::plan).filter(Objects::nonNull).toList();
    }

    /** @param slot premier ou deuxième plan, 0 ou 1 */
    public void plan(Kind kind, int slot, String id) {
        List<String> ids = new ArrayList<>(shots.getOrDefault(kind, kind.plans));
        if (slot < ids.size()) ids.remove(slot);
        if (!id.isEmpty() && !ids.contains(id)) ids.add(Math.min(slot, ids.size()), id);
        shots.put(kind, ids);
    }

    public void save(Path file) {
        version = VERSION;
        Json.write(file, this);
    }
}
