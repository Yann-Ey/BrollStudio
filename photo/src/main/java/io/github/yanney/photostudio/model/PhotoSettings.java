package io.github.yanney.photostudio.model;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class PhotoSettings {
    public static final int[][] SIZES = {{3840, 2160}, {2560, 1440}, {1920, 1080}, {2160, 3840}, {2160, 2160}};
    /** Le rendu sans shader, dans la liste des rendus. */
    public static final String PLAIN = "";
    /** Le rendu qu'on voit en montant la scène, quel qu'il soit. Aucun fichier ne peut porter ce nom. */
    public static final String SCREEN = "*";
    public static final int PICK = 0xFFE27A, OTHERS = 0xFFF6E0, ACCENT = 0xF2B33D;
    public static final int MOST_ZOOM = 6;
    /** Le grand côté d'une photo d'essai. */
    private static final int DRAFT = 1280;

    public int size;
    public boolean whole = true, empty = true, group = true, each = true, depth, skyless, shadow;
    /** Avec un shader, mettre à part la lumière que les attaques répandent autour d'elles. */
    public boolean glow = true;
    /** Prendre toutes les vues gardées, et pas seulement la vue actuelle. */
    public boolean views;
    /** Prendre toutes les versions de la scène, et pas seulement celle qu'on règle. */
    public boolean versions;
    /** Heures et angles de vue à essayer, comme « 7h 12h 18h30 » et « 30 50 70 ». Vide : ceux de la scène. */
    public String hours = "", fovs = "";
    /** Les côtés d'où faire venir la lumière, une photo pour chacun. Aucun : la lumière de la scène. */
    public Set<Sunlight.Side> lights = EnumSet.noneOf(Sunlight.Side.class);
    /** Garder chaque image en PNG, et les ranger en calques dans un fichier Photoshop. */
    public boolean png = true, psd = true;
    /** Image posée sur la vue pour cadrer, dans le dossier « guides ». */
    public String guide = "";
    public float guideStrength = .5f;
    public boolean smooth = true, hideSelf = true, hideMobs = true, hideItems = true, grid = true;
    /** Cadrage automatique : où va le sujet (0 à gauche, 1 au milieu, 2 à droite), et l'air autour, en part de la hauteur. */
    public int fitPlace = 1;
    public float fitMargin = .08f;
    /** Montrer la vue à la taille d'une miniature YouTube. */
    public boolean thumb;
    /** Comparer les miniatures sur le fond clair de YouTube, au lieu du sombre. */
    public boolean lightPage;
    /** Montrer la photo entière à côté du menu, au lieu de la laisser passer dessous. */
    public boolean beside = true;
    /** La vue gardée montrée dans un coin : 0 aucune, 1 la première. */
    public int monitor;
    /** Dessiner les vues gardées dans le monde, même hors de l'onglet des vues. */
    public boolean cameras;
    /** Les touches changées par le joueur. */
    public Map<Shortcut, Integer> keys = new EnumMap<>(Shortcut.class);
    /** Le monde est en pause pendant qu'on monte la scène. */
    public boolean freeze = true;
    /** Une série d'images par rendu : celui de l'écran, sans shader, ou un shader par son nom. */
    public Set<String> looks = new LinkedHashSet<>(Set.of(SCREEN));
    /** Couleurs autour du personnage choisi, et des autres quand il y en a plusieurs. */
    public int pick = PICK, others = OTHERS;
    /** La couleur du menu, 0xRRGGBB. */
    public int accent = ACCENT;
    /** Taille de l'interface du studio, comme dans les options du jeu. 0 : selon la hauteur de la fenêtre. */
    public int zoom;
    /** Les rubriques du menu que le joueur a ouvertes ou fermées. */
    public Map<String, Boolean> sections = new TreeMap<>();
    /** Ce qui se montre en premier dans les choix : rôles, skins, animations. */
    public Set<String> favorites = new LinkedHashSet<>();
    /** Les flèches et les anneaux autour du personnage choisi. */
    public boolean gizmo = true;
    /** Une croix au milieu de la photo. */
    public boolean cross;
    /** Cacher les boules d'expérience du monde. */
    public boolean hideOrbs = true;
    /** L'ordre des scènes et des personnages gardés : 0 par nom, 1 les plus récents, 2 les plus anciens. */
    public int sort;
    /** Objets lâchés au sol, dans le monde : sans flottement, sans rotation, impossibles à ramasser, sans gravité. */
    public boolean itemsStill, itemsFixed, itemsKept, itemsFloat;
    /** Mondes où l'on a déjà proposé de régler les règles du jeu. */
    public Set<String> asked = new LinkedHashSet<>();
    /** Pour chaque monde préparé, ses règles d'avant. */
    public Map<String, Map<String, Boolean>> rulesBefore = new TreeMap<>();
    /** Images laissées au shader pour se stabiliser avant chaque photo. */
    public int settle = 40;

    /** Clip sur fond transparent : durée en secondes, images par seconde, et un tour complet sur soi-même. */
    public float clip = 3;
    public int clipRate = 60;
    public boolean clipTurn;

    /** Blocs du décor envoyés à Blockbench autour des personnages. 0 : les personnages seuls. */
    public int benchRadius = 10;

    /** Les poignées à tirer, pour un personnage entier et pour un membre. */
    public Gizmo.Tool tool = Gizmo.Tool.MOVE, limbTool = Gizmo.Tool.TURN;
    /** Une composition prend d'abord les personnages choisis, cache les autres, et place aussi la caméra. */
    public boolean layoutChosen = true, layoutAlone = true, layoutCamera = true;
    /** Elle ne dessine une expression sur un skin que si on le lui demande. */
    public boolean layoutFaces;
    /** Tirer ou tourner un membre entraîne toute la queue, tout le cou ou tout le serpent. */
    public boolean chain;
    /** Suivre les axes du personnage au lieu de ceux du monde. */
    public boolean ownAxes;
    /** Avancer par crans : en blocs, et en degrés. */
    public boolean snap;
    public float snapMove = .25f, snapTurn = 15, snapSize = .1f;

    /** La taille d'une photo d'essai, à la place de {@link #size}. */
    private transient int[] draft;

    /** De quoi prendre vite une seule petite image de chaque version, avec le rendu de l'écran. */
    public PhotoSettings draft() {
        PhotoSettings d = new PhotoSettings();
        int most = Math.max(width(), height());
        d.draft = new int[] {width() * DRAFT / most, height() * DRAFT / most};
        d.empty = d.group = d.each = d.psd = false;
        d.versions = true;
        d.smooth = smooth;
        d.settle = settle;
        return d;
    }

    /** Vrai pour une photo d'essai, qui n'a pas sa place dans l'album. */
    public boolean isDraft() {
        return draft != null;
    }

    public int key(Shortcut s) {
        return keys.getOrDefault(s, s.usual);
    }

    /** Donne cette touche à ce raccourci. Une touche ne fait qu'une chose : celui qui l'avait la perd. */
    public void bind(Shortcut s, int key) {
        for (Shortcut o : Shortcut.values()) if (o != s && key != Shortcut.NONE && key(o) == key) keys.put(o, Shortcut.NONE);
        keys.put(s, key);
        keys.entrySet().removeIf(e -> e.getValue() == e.getKey().usual);
    }

    /** @return {@code null} si cette touche ne sert à rien ici */
    public Shortcut shortcut(int key) {
        for (Shortcut s : Shortcut.values()) if (key != Shortcut.NONE && key(s) == key) return s;
        return null;
    }

    public int width() {
        return draft != null ? draft[0] : SIZES[Math.floorMod(size, SIZES.length)][0];
    }

    public int height() {
        return draft != null ? draft[1] : SIZES[Math.floorMod(size, SIZES.length)][1];
    }

    public double aspect() {
        return width() / (double) height();
    }

    public static PhotoSettings load(Path file) {
        try {
            PhotoSettings s = new GsonBuilder().create().fromJson(Files.readString(file), PhotoSettings.class);
            if (s == null) return new PhotoSettings();
            if (s.looks == null) s.looks = new LinkedHashSet<>(Set.of(SCREEN));
            if (s.hours == null) s.hours = "";
            if (s.fovs == null) s.fovs = "";
            Set<Sunlight.Side> lights = EnumSet.noneOf(Sunlight.Side.class);
            // Un nom inconnu est lu comme null, ici aussi.
            if (s.lights != null) for (Sunlight.Side side : s.lights) if (side != null) lights.add(side);
            s.lights = lights;
            if (!s.psd) s.png = true;
            if (s.guide == null) s.guide = "";
            Map<Shortcut, Integer> keys = new EnumMap<>(Shortcut.class);
            // Un raccourci inconnu, venu d'une autre version, est lu comme null.
            if (s.keys != null) s.keys.forEach((k, v) -> {
                if (k != null && v != null) keys.put(k, v);
            });
            s.keys = keys;
            if (s.tool == null) s.tool = Gizmo.Tool.MOVE;
            if (s.limbTool == null) s.limbTool = Gizmo.Tool.TURN;
            if (!(s.snapMove > 0)) s.snapMove = .25f;
            if (!(s.snapTurn > 0)) s.snapTurn = 15;
            if (!(s.snapSize > 0)) s.snapSize = .1f;
            if (s.sections == null) s.sections = new TreeMap<>();
            s.sections.values().removeIf(java.util.Objects::isNull);
            if (s.favorites == null) s.favorites = new LinkedHashSet<>();
            s.sort = Math.clamp(s.sort, 0, 2);
            s.clip = s.clip >= .5f ? Math.min(20, s.clip) : 3;
            s.clipRate = s.clipRate == 30 ? 30 : 60;
            s.benchRadius = Math.clamp(s.benchRadius, 0, 32);
            s.zoom = Math.clamp(s.zoom, 0, MOST_ZOOM);
            s.fitPlace = Math.clamp(s.fitPlace, 0, 2);
            s.fitMargin = s.fitMargin >= 0 ? Math.min(.4f, s.fitMargin) : .08f;
            if (s.asked == null) s.asked = new LinkedHashSet<>();
            if (s.rulesBefore == null) s.rulesBefore = new TreeMap<>();
            s.rulesBefore.values().removeIf(java.util.Objects::isNull);
            s.settle = Math.max(1, Math.min(400, s.settle));
            return s;
        } catch (IOException | JsonSyntaxException e) {
            return new PhotoSettings();
        }
    }

    public void save(Path file) {
        write(file, new GsonBuilder().setPrettyPrinting().create().toJson(this));
    }

    /** Écrit un fichier d'un seul coup : si le jeu s'arrête au milieu, l'ancien est encore entier. @return faux si c'est impossible */
    public static boolean write(Path file, String json) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, json);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Écriture impossible : " + file, e);
            return false;
        }
    }
}
