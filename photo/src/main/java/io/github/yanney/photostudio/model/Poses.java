package io.github.yanney.photostudio.model;

import java.util.LinkedHashMap;
import java.util.Map;

/** Poses prêtes pour les personnages à deux bras et deux jambes. Le membre « upper » plie tout le haut du corps aux hanches. */
public final class Poses {
    public static final String UPPER = "upper", HEAD = "head", RIGHT_ARM = "right_arm", LEFT_ARM = "left_arm", RIGHT_LEG = "right_leg", LEFT_LEG = "left_leg";
    /** Les objets tenus se règlent comme des membres. */
    public static final String RIGHT_ITEM = "right_item", LEFT_ITEM = "left_item";

    private static final Map<String, Map<String, Limb>> ALL = new LinkedHashMap<>();

    static {
        pose("stand");
        pose("point", RIGHT_ARM, -92, -8, 0, LEFT_ARM, 12, 0, -8, UPPER, 0, -10, 0, RIGHT_LEG, -8, 0, 4, LEFT_LEG, 10, 0, -4);
        pose("victory", RIGHT_ARM, -172, 0, -24, LEFT_ARM, -172, 0, 24, UPPER, -8, 0, 0, HEAD, -14, 0, 0, RIGHT_LEG, 0, 0, 9, LEFT_LEG, 0, 0, -9);
        pose("throw", RIGHT_ARM, -150, 18, 0, LEFT_ARM, -48, 0, -14, UPPER, 14, 24, 0, RIGHT_LEG, 34, 0, 4, LEFT_LEG, -38, 0, -4);
        pose("fight", RIGHT_ARM, -74, -24, 0, LEFT_ARM, -60, 34, 0, UPPER, 12, 14, 0, RIGHT_LEG, 26, 0, 6, LEFT_LEG, -24, 0, -6);
        pose("run", RIGHT_ARM, 62, 0, 6, LEFT_ARM, -78, 0, -6, UPPER, 18, 0, 0, HEAD, -14, 0, 0, RIGHT_LEG, -62, 0, 0, LEFT_LEG, 52, 0, 0);
        pose("shock", RIGHT_ARM, -148, -34, 0, LEFT_ARM, -148, 34, 0, UPPER, -14, 0, 0, HEAD, -8, 0, 0, RIGHT_LEG, -10, 0, 7, LEFT_LEG, 12, 0, -7);
        pose("crossed", RIGHT_ARM, -54, -42, 0, LEFT_ARM, -60, 42, 0, RIGHT_LEG, 0, 0, 5, LEFT_LEG, 0, 0, -5);
        pose("wave", RIGHT_ARM, -165, 0, -26, LEFT_ARM, 4, 0, -7, HEAD, 0, 0, 8, RIGHT_LEG, 0, 0, 4, LEFT_LEG, 0, 0, -4);
        pose("sit", RIGHT_LEG, -84, 14, 0, LEFT_LEG, -84, -14, 0, RIGHT_ARM, -32, 0, 4, LEFT_ARM, -32, 0, -4);
        pose("fall", RIGHT_ARM, -128, 0, -48, LEFT_ARM, -116, 0, 48, UPPER, -24, 0, 0, HEAD, 18, 0, 0, RIGHT_LEG, -48, 0, 14, LEFT_LEG, -22, 0, -14);
    }

    private Poses() {}

    private static void pose(String id, Object... limbs) {
        Map<String, Limb> map = new LinkedHashMap<>();
        for (int i = 0; i < limbs.length; i += 4) map.put((String) limbs[i], new Limb((int) limbs[i + 1], (int) limbs[i + 2], (int) limbs[i + 3]));
        ALL.put(id, map);
    }

    public static Iterable<String> ids() {
        return ALL.keySet();
    }

    /** Remplace les rotations ; les tailles et les objets tenus déjà réglés restent. */
    public static void apply(Figure f, String id) {
        for (String part : new String[] {UPPER, HEAD, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG}) {
            Limb limb = f.limb(part), wanted = ALL.get(id).getOrDefault(part, new Limb());
            limb.rx = wanted.rx;
            limb.ry = wanted.ry;
            limb.rz = wanted.rz;
            limb.px = limb.py = limb.pz = 0;
            f.limb(part, limb);
        }
    }
}
