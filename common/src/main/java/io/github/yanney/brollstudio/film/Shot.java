package io.github.yanney.brollstudio.film;

import io.github.yanney.brollstudio.actor.Role;
import io.github.yanney.brollstudio.camera.CameraMove;
import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.scene.Scene;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Un plan à filmer. Les champs sont simples : la file d'attente est écrite telle quelle en JSON. */
public final class Shot {
    public static final String SELF = "self", TARGET = "target", TAKES = "takes", SCENE = "scene:";

    public String name = "";
    public String source = SELF;
    public String move = "orbit";
    public double seconds = 5, speed = 1, distance = 1;
    /** Pour une scène : qui joue, qui est cadré, à partir de quel tick, et où elle est posée. */
    public List<String> roles = new ArrayList<>();
    public List<Integer> framed = new ArrayList<>();
    public int from;
    public Vec origin = Vec.ZERO;
    public double yaw;
    public boolean done;

    public CameraMove camera() {
        CameraMove m = CameraMove.byId(move);
        return m == null ? CameraMove.ORBIT : m;
    }

    public static List<Shot> of(Scene scene, List<String> roles, Vec origin, double yaw) {
        List<Shot> shots = new ArrayList<>();
        int n = 1;
        for (Scene.Angle a : scene.angles) {
            Shot s = new Shot();
            s.name = scene.id + "_" + n++ + "_" + a.move().id();
            s.source = SCENE + scene.id;
            s.move = a.move().id();
            s.seconds = a.seconds();
            s.speed = a.speed();
            s.distance = a.distance();
            s.roles = new ArrayList<>(roles);
            s.framed = new ArrayList<>(a.actors());
            s.from = a.from();
            s.origin = origin;
            s.yaw = yaw;
            shots.add(s);
        }
        return shots;
    }

    /**
     * Une ligne de la liste de plans, par exemple {@code orbite ; pokemon:pikachu shiny=yes ; 5s ; ralenti 4}.
     * L'ordre des morceaux est libre et tout est facultatif sauf le mouvement.
     *
     * @return {@code null} si aucun mouvement de caméra n'est reconnu
     */
    public static Shot parse(String line) {
        Shot s = new Shot();
        boolean moved = false;
        for (String raw : line.split(";")) {
            String part = raw.trim(), low = part.toLowerCase(Locale.ROOT);
            CameraMove m = MoveNames.find(low);
            if (m != null) {
                s.move = m.id();
                moved = true;
            } else if (low.matches("\\d+([.,]\\d+)?\\s*s(ec.*)?")) {
                s.seconds = Math.clamp(number(low), .5, 60);
            } else if (low.matches("(ralenti|x)\\s*\\d+([.,]\\d+)?")) {
                double n = number(low);
                s.speed = Math.clamp(low.startsWith("x") ? n : 1 / Math.max(.25, n), .05, 4);
            } else if (part.startsWith(Role.POKEMON + ":") || part.startsWith(Role.MOB + ":") || part.startsWith(Role.PLAYER + ":")) {
                s.roles = new ArrayList<>(List.of(part));
                s.source = SCENE;
            } else if (low.equals("cible") || low.equals("target")) {
                s.source = TARGET;
            } else if (low.equals("prises") || low.equals("takes")) {
                s.source = TAKES;
            } else if (!part.isEmpty()) {
                s.name = part;
            }
        }
        if (s.name.isEmpty()) s.name = s.move;
        return moved ? s : null;
    }

    private static double number(String s) {
        return Double.parseDouble(s.replaceAll("[^\\d.,]", "").replace(',', '.'));
    }
}
