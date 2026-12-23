package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Ease;
import io.github.yanney.photostudio.math.Vec;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Monte la scène d'un temps fort : qui en fait partie, et d'où le photographier. */
public final class Scout {
    /** Ce que quelqu'un vient faire dans le replay. */
    public enum Part {
        /** Celui qui filmait. */
        SELF, PLAYER,
        /** Un Pokémon sorti par un joueur. */
        PARTNER,
        /** Un dresseur qui n'est pas un joueur. */
        TRAINER, OTHER,
        /** Une Poké Ball lancée, ou qui bouge au sol. */
        BALL
    }

    /** Quelqu'un vu à cet instant. @param name comme le jeu l'écrit, pour le reconnaître dans le nom du temps fort */
    public record Seen(Figure figure, String name, Part part) {}

    /** Un personnage vu de loin : son milieu, son rayon, vers où il regarde, et combien son visage compte. */
    public record Body(Vec middle, double size, float yaw, double weight) {}

    /** Un joueur plus loin que ça n'a rien à voir avec ce qui se passe, et un dresseur plus loin que ça de ses Pokémon non plus. */
    private static final double COMPANY = 12, CORNER = 14;
    /** Un personnage à cette distance d'un endroit noté est celui qui y était : la note n'est prise qu'une fois par seconde. */
    private static final double SAME = 4;
    /** De combien tourner entre deux angles essayés, et entre deux angles proposés. */
    private static final int TURN = 15, APART = 45;
    /** À la hauteur des personnages, et d'un peu plus haut. */
    private static final float[] PITCHES = {2, 16};
    /** La moitié d'une photo, à un bloc, avec l'angle de vue de départ, une fois l'air laissé autour. */
    private static final double HALF = .9 * Math.tan(Math.toRadians(25));
    /** Des bras et des ailes dépassent du corps : pour ne pas être caché, il faut s'en écarter un peu plus. */
    private static final double ARMS = 1.4;
    /** Un mur qui ne prend que ce reste du recul voulu ne gêne pas. */
    private static final double OPEN = .8;

    private Scout() {}

    /** Ceux qui font le moment, le sujet en premier. Les autres sont là aussi, mais ce sont des passants. */
    public static List<Figure> actors(Highlight h, List<Seen> all) {
        Seen self = all.stream().filter(s -> s.part == Part.SELF).findFirst().orElse(null);
        List<Seen> kept = new ArrayList<>();
        Seen star = star(h, all, self);
        if (star != null) kept.add(star);
        for (Vec at : h.team()) add(kept, nearest(all.stream().filter(s -> s.figure.isPokemon() && !kept.contains(s)).toList(), at, SAME));
        add(kept, self);
        Vec center = self != null ? at(self) : star != null ? at(star) : null;
        for (Seen s : all) {
            boolean near = center != null && at(s).sub(center).length() <= COMPANY;
            if (near && (s.part == Part.PLAYER || s.part == Part.PARTNER && !h.kind().fight())) add(kept, s);
            // La Ball est entre celui qui la lance et le Pokémon, ou au pied de celui-ci.
            if (h.kind().sort == Highlight.Sort.BALLS && s.part == Part.BALL && (near || star != null && at(s).sub(at(star)).length() <= COMPANY)) add(kept, s);
            // Le dresseur d'en face se tient derrière son Pokémon.
            if (h.kind().fight() && (s.part == Part.TRAINER || s.part == Part.PLAYER) && h.star() != null && at(s).sub(h.star()).length() <= CORNER) add(kept, s);
        }
        // Personne de connu : le plus proche vaut mieux qu'une photo vide.
        if (kept.isEmpty() && !all.isEmpty()) kept.add(all.getFirst());
        return kept.stream().map(Seen::figure).toList();
    }

    private static void add(List<Seen> kept, Seen s) {
        if (s != null && !kept.contains(s)) kept.add(s);
    }

    private static Vec at(Seen s) {
        return new Vec(s.figure.x, s.figure.y, s.figure.z);
    }

    private static Seen nearest(List<Seen> all, Vec to, double most) {
        return all.stream().filter(s -> at(s).sub(to).length() <= most).min(Comparator.comparingDouble(s -> at(s).sub(to).length())).orElse(null);
    }

    /** Le Pokémon du repère : son nom y est, « Shiny Pikachu ». Sinon, celui que le joueur regardait. */
    private static Seen star(Highlight h, List<Seen> all, Seen self) {
        Vec near = h.star() != null ? h.star() : self != null ? at(self) : null;
        boolean shiny = h.kind() == Highlight.Kind.SHINY;
        List<Seen> named = all.stream().filter(s -> s.figure.isPokemon() && Names.holds(h.name(), s.name)).toList();
        // « Mewtwo » contient aussi « Mew » : le nom le plus long est le bon.
        int longest = named.stream().mapToInt(s -> s.name.length()).max().orElse(0);
        named = named.stream().filter(s -> s.name.length() == longest).toList();
        if (shiny && named.stream().anyMatch(s -> s.figure.role.contains(" shiny"))) named = named.stream().filter(s -> s.figure.role.contains(" shiny")).toList();
        // Dans un combat entre deux Ronflex, le sien n'est pas le sujet.
        if (named.size() > 1 && named.stream().anyMatch(s -> s.part != Part.PARTNER)) named = named.stream().filter(s -> s.part != Part.PARTNER).toList();
        if (!named.isEmpty()) return near == null ? named.getFirst() : nearest(named, near, Double.MAX_VALUE);
        return h.star() == null || h.kind().sort == Highlight.Sort.FAILS ? null : nearest(all.stream().filter(s -> s.part != Part.SELF && s.part != Part.BALL).toList(), h.star(), SAME);
    }

    /**
     * Les sens où regarder, le meilleur d'abord, assez différents les uns des autres : on y voit les visages, le sujet est grand,
     * personne n'en cache un autre, et rien ne bouche la vue.
     * @param who le sujet en premier
     */
    public static List<PhotoScene.Shot> angles(List<Body> who, double aspect, Fit.Eye eye) {
        record Try(PhotoScene.Shot shot, double worth) {}
        List<Try> all = new ArrayList<>();
        Vec middle = eye.middle();
        for (int yaw = -180; yaw < 180; yaw += TURN) for (float pitch : PITCHES) {
            PhotoScene.Shot s = new PhotoScene.Shot();
            s.yaw = yaw;
            s.pitch = pitch;
            double p = Math.toRadians(pitch);
            Vec flat = Vec.heading(yaw), ahead = new Vec(flat.x() * Math.cos(p), -Math.sin(p), flat.z() * Math.cos(p));
            Vec from = middle.sub(ahead.scale(back(who, middle, ahead, flat, aspect)));
            s.x = from.x();
            s.y = from.y();
            s.z = from.z();
            // De trop près, tout le monde ne tient plus dans la photo.
            double worth = 6 * Math.min(1, eye.free(middle, from) / OPEN) - pitch / 200;
            for (Body b : who) worth += b.weight * (face(b, from) - .5 * (1 - eye.free(b.middle, from)));
            // Le sujet se voit mieux devant que derrière les autres.
            if (!who.isEmpty()) worth += Math.min(1, 2 * who.getFirst().size / along(who.getFirst().middle.sub(from), ahead) / HALF);
            for (int i = 0; i < who.size(); i++) for (int j = i + 1; j < who.size(); j++) worth -= hidden(who.get(i), who.get(j), from, flat);
            all.add(new Try(s, worth));
        }
        all.sort(Comparator.comparingDouble(Try::worth).reversed());
        List<PhotoScene.Shot> kept = new ArrayList<>();
        for (Try t : all) if (kept.stream().allMatch(k -> Math.abs(Ease.wrap(k.yaw - t.shot.yaw)) >= APART)) kept.add(t.shot);
        return kept;
    }

    /** De combien reculer dans ce sens pour que tout le monde tienne dans la photo. */
    private static double back(List<Body> who, Vec middle, Vec ahead, Vec flat, double aspect) {
        Vec right = right(flat), up = new Vec(-ahead.y() * flat.x(), along(ahead, flat), -ahead.y() * flat.z());
        double far = 2;
        for (Body b : who) {
            Vec to = b.middle.sub(middle);
            double x = (Math.abs(along(to, right)) + b.size) / aspect, y = Math.abs(along(to, up)) + b.size;
            far = Math.max(far, Math.max(x, y) / HALF - along(to, ahead));
        }
        return far;
    }

    private static Vec right(Vec flat) {
        return new Vec(-flat.z(), 0, flat.x());
    }

    /** 1 pour un visage vu de face ou de trois quarts, presque rien de profil, et moins que rien de dos. */
    private static double face(Body b, Vec from) {
        Vec to = from.sub(b.middle);
        double turn = Math.abs(Ease.wrap(to.yaw() - b.yaw));
        return turn <= 55 ? 1 : turn <= 100 ? (100 - turn) / 45 : -.6 * (turn - 100) / 80;
    }

    /** Combien le plus proche des deux cache l'autre. Un petit devant un grand ne le cache pas. */
    private static double hidden(Body a, Body b, Vec from, Vec ahead) {
        double farA = along(a.middle.sub(from), ahead), farB = along(b.middle.sub(from), ahead);
        if (farA < .1 || farB < .1) return 1;
        Vec right = right(ahead);
        double x = Math.abs(along(a.middle.sub(from), right) / farA - along(b.middle.sub(from), right) / farB), room = ARMS * (a.size / farA + b.size / farB);
        double over = Math.max(0, 1 - x / room);
        Body front = farA < farB ? a : b, back = farA < farB ? b : a;
        return 2.2 * over * Math.min(1, front.size / back.size);
    }

    private static double along(Vec v, Vec way) {
        return v.x() * way.x() + v.y() * way.y() + v.z() * way.z();
    }
}
