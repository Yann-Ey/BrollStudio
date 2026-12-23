package io.github.yanney.photostudio.model;

import java.util.LinkedHashMap;
import java.util.Map;

/** Poses prêtes pour les personnages à deux bras et deux jambes. Le membre « upper » plie tout le haut du corps aux hanches. */
public final class Poses {
    public static final String UPPER = "upper", HEAD = "head", RIGHT_ARM = "right_arm", LEFT_ARM = "left_arm", RIGHT_LEG = "right_leg", LEFT_LEG = "left_leg";
    /** Les objets tenus se règlent comme des membres. */
    public static final String RIGHT_ITEM = "right_item", LEFT_ITEM = "left_item";

    /** La main ou le pied d'un membre : l'attraper plie le coude ou le genou. */
    public static final String LOW = "#low";

    private static final Map<String, Map<String, Limb>> ALL = new LinkedHashMap<>();

    static {
        pose("stand");
        pose("point", RIGHT_ARM, -92, -8, 0, LEFT_ARM, 12, 0, -8, UPPER, 0, -10, 0, RIGHT_LEG, -8, 0, 4, LEFT_LEG, 10, 0, -4);
        pose("victory", RIGHT_ARM, -172, 0, -24, LEFT_ARM, -172, 0, 24, UPPER, -8, 0, 0, HEAD, -14, 0, 0, RIGHT_LEG, 0, 0, 9, LEFT_LEG, 0, 0, -9);
        pose("throw", RIGHT_ARM, -150, 18, 0, LEFT_ARM, -48, 0, -14, UPPER, 14, 24, 0, RIGHT_LEG, 34, 0, 4, LEFT_LEG, -38, 0, -4);
        pose("fight", RIGHT_ARM, -74, -24, 0, LEFT_ARM, -60, 34, 0, UPPER, 12, 14, 0, RIGHT_LEG, 26, 0, 6, LEFT_LEG, -24, 0, -6);
        pose("run", RIGHT_ARM, 62, 0, 6, LEFT_ARM, -78, 0, -6, UPPER, 18, 0, 0, HEAD, -14, 0, 0, RIGHT_LEG, -62, 0, 0, LEFT_LEG, 52, 0, 0);
        pose("shock", RIGHT_ARM, -148, -34, 0, LEFT_ARM, -148, 34, 0, UPPER, -14, 0, 0, HEAD, -8, 0, 0, RIGHT_LEG, -10, 0, 7, LEFT_LEG, 12, 0, -7);
        pose("crossed", RIGHT_ARM, -40, 0, -7, LEFT_ARM, -46, 0, 7, RIGHT_LEG, 0, 0, 5, LEFT_LEG, 0, 0, -5);
        pose("wave", RIGHT_ARM, -165, 0, -26, LEFT_ARM, 4, 0, -7, HEAD, 0, 0, 8, RIGHT_LEG, 0, 0, 4, LEFT_LEG, 0, 0, -4);
        pose("sit", RIGHT_LEG, -84, 14, 0, LEFT_LEG, -84, -14, 0, RIGHT_ARM, -32, 0, 4, LEFT_ARM, -32, 0, -4);
        pose("fall", RIGHT_ARM, -128, 0, -48, LEFT_ARM, -116, 0, 48, UPPER, -24, 0, 0, HEAD, 18, 0, 0, RIGHT_LEG, -48, 0, 14, LEFT_LEG, -22, 0, -14);
        pose("chair", RIGHT_LEG, -88, 6, 0, LEFT_LEG, -88, -6, 0, RIGHT_ARM, -34, 0, 4, LEFT_ARM, -34, 0, -4);
        pose("kneel", RIGHT_LEG, -84, 0, 0, LEFT_LEG, 6, 0, 0, RIGHT_ARM, -48, 0, 0, LEFT_ARM, 8, 0, -6, UPPER, 8, 0, 0);
        pose("think", RIGHT_ARM, -38, 0, -19, LEFT_ARM, -44, 0, 10, HEAD, 8, 0, 6, RIGHT_LEG, 0, 0, 4, LEFT_LEG, 0, 0, -4);
        pose("hips", RIGHT_ARM, 17, 0, 23, LEFT_ARM, 17, 0, -23, RIGHT_LEG, 0, 0, 7, LEFT_LEG, 0, 0, -7);
        pose("flex", RIGHT_ARM, 0, 0, 83, LEFT_ARM, 0, 0, -83, RIGHT_LEG, 0, 0, 8, LEFT_LEG, 0, 0, -8);
        fold("chair", RIGHT_LEG, 88, 0, LEFT_LEG, 88, 0, RIGHT_ARM, 40, 0, LEFT_ARM, 40, 0);
        fold("kneel", RIGHT_LEG, 84, 0, LEFT_LEG, 90, 0, RIGHT_ARM, 30, 0);
        fold("think", RIGHT_ARM, 86, 55, LEFT_ARM, 72, -78);
        fold("hips", RIGHT_ARM, 60, 46, LEFT_ARM, 60, -46);
        fold("flex", RIGHT_ARM, 90, -79, LEFT_ARM, 90, 79);
        fold("run", RIGHT_ARM, 80, 0, LEFT_ARM, 85, 0, RIGHT_LEG, 70, 0, LEFT_LEG, 30, 0);
        fold("throw", RIGHT_ARM, 40, 180, LEFT_ARM, 25, 0, LEFT_LEG, 30, 0);
        fold("fight", RIGHT_ARM, 70, 0, LEFT_ARM, 80, 0, RIGHT_LEG, 20, 0, LEFT_LEG, 30, 0);
        fold("shock", RIGHT_ARM, 50, 0, LEFT_ARM, 50, 0, RIGHT_LEG, 15, 0);
        fold("crossed", RIGHT_ARM, 58, 81, LEFT_ARM, 58, -81);
        sink("sit", 10);
        sink("chair", 6);
        sink("kneel", 6);
        fold("fall", RIGHT_LEG, 60, 0, LEFT_LEG, 35, 0, RIGHT_ARM, 25, 0);
    }

    private Poses() {}

    private static void pose(String id, Object... limbs) {
        Map<String, Limb> map = new LinkedHashMap<>();
        for (int i = 0; i < limbs.length; i += 4) map.put((String) limbs[i], new Limb((int) limbs[i + 1], (int) limbs[i + 2], (int) limbs[i + 3]));
        ALL.put(id, map);
    }

    /** Le coude ou le genou de chaque membre : l'angle, puis le sens. */
    private static void fold(String id, Object... limbs) {
        for (int i = 0; i < limbs.length; i += 3) {
            Limb limb = ALL.get(id).get((String) limbs[i]);
            limb.bend = (int) limbs[i + 1];
            limb.bendTo = (int) limbs[i + 2];
        }
    }

    /** Descend tout le corps, en pixels : plier les genoux sans ça laisserait le personnage en l'air. */
    private static void sink(String id, float pixels) {
        for (String part : new String[] {UPPER, RIGHT_LEG, LEFT_LEG}) ALL.get(id).computeIfAbsent(part, k -> new Limb()).py = pixels;
    }

    public static boolean folds(String part) {
        return part.equals(RIGHT_ARM) || part.equals(LEFT_ARM) || isLeg(part);
    }

    public static boolean isLeg(String part) {
        return part.equals(RIGHT_LEG) || part.equals(LEFT_LEG);
    }

    public static java.util.Collection<String> ids() {
        return ALL.keySet();
    }

    /** Remplace les rotations ; les tailles et les objets tenus déjà réglés restent. */
    public static void apply(Figure f, String id) {
        for (String part : new String[] {UPPER, HEAD, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG}) {
            Limb limb = f.limb(part), wanted = ALL.get(id).getOrDefault(part, new Limb());
            limb.rx = wanted.rx;
            limb.ry = wanted.ry;
            limb.rz = wanted.rz;
            limb.bend = wanted.bend;
            limb.bendTo = wanted.bendTo;
            limb.px = limb.pz = 0;
            limb.py = wanted.py;
            f.limb(part, limb);
        }
    }
}
