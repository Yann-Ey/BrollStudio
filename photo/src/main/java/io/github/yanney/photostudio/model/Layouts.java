package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Vec;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Des compositions de miniature toutes prêtes : qui se tient où, de quelle taille et dans quelle pose, et d'où on les regarde.
 * Tout se compte depuis la caméra, en blocs : rapetisser le tout donne exactement la même image.
 */
public final class Layouts {
    /** Leur rubrique, quand on choisit ce qui entre dans la scène. */
    public static final String KIND = "layout:";
    /** La hauteur d'un joueur debout. */
    public static final double MAN = 1.9;

    /** Ce que fait un Pokémon : les poses de son modèle, de la plus parlante à la plus courante. */
    public enum Act {
        STILL, BATTLE("battle-standing", "battle_standing", "battle-idle", "battle_idle"), RUN("running", "run", "sprinting", "walking", "walk");

        private final List<String> poses;

        Act(String... poses) {
            this.poses = List.of(poses);
        }

        /** @param known les attitudes de ce modèle @return vide pour garder sa pose normale */
        public String stance(List<String> known) {
            return poses.stream().map(Stance::named).filter(known::contains).findFirst().orElse("");
        }
    }

    /**
     * Une place dans l'image.
     * @param role  celui qui l'occupe tant que personne d'autre n'est choisi
     * @param right de côté, puis devant la caméra, puis au-dessus du sol
     * @param turn  0 face à la caméra ; il se tourne vers la droite de l'image, 90 de profil, 180 de dos
     * @param tall  la hauteur et la largeur qu'il ne dépasse pas
     * @param pose  pour un joueur ; pour une Ball, ce qu'elle fait
     * @param looks le numéro de celui qu'il regarde, ou -1
     */
    public record Place(String role, double right, double ahead, double up, float turn, double tall, double wide, String pose, Mood mood, Act act, int looks) {
        /** Le cadre qu'il occupe à peu près dans une image large, de 0 à 1 : gauche, haut, droite, bas. */
        public float[] box(Layout in) {
            float[] top = in.see(right, ahead, up + tall), low = in.see(right, ahead, up);
            float half = (low[1] - top[1]) * (float) Math.min(1, wide / tall) / 2 * 9 / 16;
            return new float[] {low[0] - half, top[1], low[0] + half, low[1]};
        }

        public boolean back() {
            return Math.abs(turn) > 90;
        }
    }

    /** @param high la hauteur de la caméra au-dessus du sol @param pitch négatif quand elle regarde vers le haut */
    public record Layout(String id, double high, float pitch, float fov, List<Place> places) {
        /** Où un point se voit dans une image large, de 0 à 1. */
        private float[] see(double right, double ahead, double up) {
            Vector3f v = new Vector3f((float) right, (float) (up - high), (float) -ahead).rotateX((float) Math.toRadians(pitch));
            float half = (float) Math.tan(Math.toRadians(fov) / 2) * Math.max(.1f, -v.z);
            return new float[] {.5f + v.x / half / 2 * 9 / 16, .5f - v.y / half / 2};
        }

        /** La hauteur de l'horizon dans l'image, de 0 en haut à 1 en bas. */
        public float horizon() {
            return see(0, 1e4, high)[1];
        }

        /** La distance où se tient le premier : c'est lui qu'on pose là où la caméra regardait. */
        public double focus() {
            return places.getFirst().ahead;
        }

        /** Le point d'une place, sur le sol. @param foot le sol sous la caméra @param yaw le sens de la caméra @param size 1 : grandeur nature */
        public Vec at(Place p, Vec foot, double yaw, double size) {
            return new Vec(p.right * size, p.up * size, p.ahead * size).toWorld(foot, yaw);
        }

        /**
         * Donne une place à ceux qui sont déjà choisis : un joueur prend d'abord celle d'un joueur, un Pokémon celle d'un Pokémon.
         * @return un par place, {@code null} quand il faut ajouter celui de la composition
         */
        public Figure[] cast(List<Figure> chosen) {
            Figure[] cast = new Figure[places.size()];
            List<Figure> left = new ArrayList<>(chosen);
            seat(cast, left, (f, p) -> f.kind().equals(p.kind()));
            seat(cast, left, (f, p) -> true);
            return cast;
        }

        private void seat(Figure[] cast, List<Figure> left, java.util.function.BiPredicate<Figure, Figure> suits) {
            for (int i = 0; i < cast.length; i++) {
                if (cast[i] != null) continue;
                Figure usual = new Figure();
                usual.role = places.get(i).role;
                Predicate<Figure> fits = f -> suits.test(f, usual);
                cast[i] = left.stream().filter(fits).findFirst().orElse(null);
                left.remove(cast[i]);
            }
        }
    }

    private static final Map<String, Layout> ALL = new LinkedHashMap<>();
    private static final String ME = Figure.PLAYER;

    static {
        put("duel", .9, -6, 40, mon("charizard", -1.7, 5.6, 50, 3.1, 4.5, Act.BATTLE, 1), mon("blastoise", 1.85, 5.6, -50, 3, 3.8, Act.BATTLE, 0));
        put("choice", 1.6, 8, 36, mon("bulbasaur", -1.45, 3.8, 12, 1.05, 1.5, Act.STILL, -1), mon("charmander", 0, 3.9, 0, 1.05, 1.5, Act.STILL, -1), mon("squirtle", 1.45, 3.8, -12, 1.05, 1.5, Act.STILL, -1),
                man(ME, 0, 4.9, 0, "think", Mood.SLY, -1));
        put("giant", 1.25, -11.5f, 45, man(ME, -.95, 2, 22, "shock", Mood.SHOCKED, -1), mon("gyarados", 2.4, 11, -20, 8, 14, Act.BATTLE, 0));
        put("facing", .6, -16.5f, 50, man(ME, -1.25, 4.2, 165, "stand", Mood.OWN, 1), mon("gyarados", 1.6, 10.5, 0, 8.6, 14, Act.BATTLE, 0));
        put("trainers", 1.7, 3, 45, man(ME, -1.05, 2.2, 155, "point", Mood.OWN, 2), mon("pikachu", -.15, 4, 150, 1.3, 1.8, Act.BATTLE, 2), mon("lucario", 1.45, 5.4, -20, 2.2, 3, Act.BATTLE, 1),
                man(ME + "MHF_Alex", 3, 6.7, -15, "crossed", Mood.SLY, 0));
        put("chase", .7, -10, 50, man(ME, -.85, 2.7, 8, "run", Mood.SCARED, -1), mon("tyranitar", .8, 6, -4, 4.5, 7, Act.RUN, 0));
        put("throw", 1.2, -3, 45, man(ME, -.55, 3.3, 14, "throw", Mood.ANGRY, 1), new Place(Figure.BALL + "poke_ball", .42, 1.5, 1.25, 0, .5, .5, "flying", Mood.OWN, Act.STILL, -1));
        put("team", 1.4, 4, 45, man(ME, 0, 4.4, 0, "hips", Mood.HAPPY, -1), mon("charizard", -1.9, 6.2, 18, 2.4, 2.8, Act.STILL, -1), mon("lucario", 1.3, 6.2, -18, 2.5, 2.6, Act.STILL, -1),
                mon("pikachu", -1.35, 4.1, 12, .95, 1.2, Act.STILL, -1), mon("gengar", 1.7, 4.1, -12, 1.15, 1.4, Act.STILL, -1), mon("snorlax", -3.9, 7, 25, 2.5, 3, Act.STILL, -1), mon("dragonite", 3.8, 7, -25, 2.6, 3, Act.STILL, -1));
    }

    private Layouts() {}

    private static Place mon(String species, double right, double ahead, float turn, double tall, double wide, Act act, int looks) {
        return new Place(Figure.POKEMON + species, right, ahead, 0, turn, tall, wide, "stand", Mood.OWN, act, looks);
    }

    private static Place man(String role, double right, double ahead, float turn, String pose, Mood mood, int looks) {
        return new Place(role, right, ahead, 0, turn, MAN, 2.2, pose, mood, Act.STILL, looks);
    }

    private static void put(String id, double high, float pitch, float fov, Place... places) {
        ALL.put(id, new Layout(id, high, pitch, fov, List.of(places)));
    }

    /** Leurs noms, dans l'ordre de la liste : {@code layout:duel}… */
    public static List<String> names() {
        return ALL.keySet().stream().map(KIND::concat).toList();
    }

    /** @param name avec ou sans sa rubrique @return {@code null} si elle n'existe pas */
    public static Layout of(String name) {
        return ALL.get(name.startsWith(KIND) ? name.substring(KIND.length()) : name);
    }
}
