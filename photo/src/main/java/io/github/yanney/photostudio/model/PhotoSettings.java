package io.github.yanney.photostudio.model;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

public final class PhotoSettings {
    public static final int[][] SIZES = {{3840, 2160}, {2560, 1440}, {1920, 1080}, {2160, 3840}, {2160, 2160}};
    /** Le rendu sans shader, dans la liste des rendus. */
    public static final String PLAIN = "";

    public int size;
    public boolean whole = true, empty = true, group = true, each = true, depth, skyless;
    /** Prendre toutes les vues gardées, et pas seulement la vue actuelle. */
    public boolean views;
    /** Heures et angles de vue à essayer, comme « 7h 12h 18h30 » et « 30 50 70 ». Vide : ceux de la scène. */
    public String hours = "", fovs = "";
    /** Image posée sur la vue pour cadrer, dans le dossier « guides ». */
    public String guide = "";
    public float guideStrength = .5f;
    public boolean smooth = true, hideSelf = true, hideMobs = true, grid = true;
    /** Montrer la vue à la taille d'une miniature YouTube. */
    public boolean thumb;
    /** Le monde est en pause pendant qu'on monte la scène. */
    public boolean freeze = true;
    /** Une série d'images par rendu : sans shader, puis chaque shader coché. */
    public Set<String> looks = new LinkedHashSet<>(Set.of(PLAIN));
    /** Images laissées au shader pour se stabiliser avant chaque photo. */
    public int settle = 40;

    /** Clip sur fond transparent : durée en secondes, images par seconde, et un tour complet sur soi-même. */
    public float clip = 3;
    public int clipRate = 60;
    public boolean clipTurn;

    /** Les poignées à tirer, pour un personnage entier et pour un membre. */
    public Gizmo.Tool tool = Gizmo.Tool.MOVE, limbTool = Gizmo.Tool.TURN;
    /** Suivre les axes du personnage au lieu de ceux du monde. */
    public boolean ownAxes;
    /** Avancer par crans : en blocs, et en degrés. */
    public boolean snap;
    public float snapMove = .25f, snapTurn = 15;

    public int width() {
        return SIZES[Math.floorMod(size, SIZES.length)][0];
    }

    public int height() {
        return SIZES[Math.floorMod(size, SIZES.length)][1];
    }

    public double aspect() {
        return width() / (double) height();
    }

    public static PhotoSettings load(Path file) {
        try {
            PhotoSettings s = new GsonBuilder().create().fromJson(Files.readString(file), PhotoSettings.class);
            if (s == null) return new PhotoSettings();
            if (s.looks == null) s.looks = new LinkedHashSet<>(Set.of(PLAIN));
            if (s.hours == null) s.hours = "";
            if (s.fovs == null) s.fovs = "";
            if (s.guide == null) s.guide = "";
            if (s.tool == null) s.tool = Gizmo.Tool.MOVE;
            if (s.limbTool == null) s.limbTool = Gizmo.Tool.TURN;
            if (!(s.snapMove > 0)) s.snapMove = .25f;
            if (!(s.snapTurn > 0)) s.snapTurn = 15;
            s.clip = s.clip >= .5f ? Math.min(20, s.clip) : 3;
            s.clipRate = s.clipRate == 30 ? 30 : 60;
            s.settle = Math.max(1, Math.min(400, s.settle));
            return s;
        } catch (IOException | JsonSyntaxException e) {
            return new PhotoSettings();
        }
    }

    public void save(Path file) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(this));
        } catch (IOException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Réglages non enregistrés", e);
        }
    }
}
