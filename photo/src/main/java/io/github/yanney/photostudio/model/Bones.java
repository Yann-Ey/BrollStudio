package io.github.yanney.photostudio.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Devine quel membre porte chaque pièce d'équipement sur un corps qui n'a pas forme humaine. Seuls les noms des membres
 * sont connus, comme {@code body/torso/arm_left/arm_left2}.
 */
public final class Bones {
    /** Ce qui se dessine sur un membre. */
    public enum Piece { ITEM, HEAD, BODY, RIGHT_ARM, LEFT_ARM, WAIST, RIGHT_LEG, LEFT_LEG, RIGHT_FOOT, LEFT_FOOT }

    public record Worn(String key, Piece piece) {}

    /** Les réglages de chaque pièce portée se rangent avec ceux des membres, sous ces noms. */
    private static final List<String> KEYS = List.of(Poses.RIGHT_ITEM, Poses.LEFT_ITEM, "gear_feet", "gear_legs", "gear_chest", "gear_head");
    public static final String CAPE = "gear_cape";

    private static final Pattern HEAD = word("head"), FACE = word("skull|face|neck"), MOUTH = word("mouth|snout|beak|jaw"), CHEST = word("torso|chest"), BODY = word("body|shell|abdomen"),
            ARM = word("(?:upper|fore|lower)?_?arm"), HAND = word("hand|paw|claw|fist"), WING = word("wing"), LEG = word("(?:upper|lower)?_?leg|thigh|shin|calf"), FOOT = word("foot|feet|hoof|ankle");

    private Bones() {}

    private static Pattern word(String words) {
        // « arm » mais pas « armor » ni « charm ».
        return Pattern.compile("(?:^|_)(?:" + words + ")(?:_|\\d|$)");
    }

    public static String key(int slot) {
        return KEYS.get(slot);
    }

    /**
     * @param keys tous les membres, un parent toujours avant ses enfants
     * @param slot la case d'équipement, dans l'ordre de {@link Figure#gear}
     * @param hook le membre choisi à la main, ou vide
     */
    public static List<Worn> wear(Collection<String> keys, int slot, String hook) {
        List<Worn> all = new ArrayList<>();
        if (!hook.isEmpty()) {
            if (!keys.contains(hook)) return all;
            all.add(new Worn(hook, piece(slot, hook)));
            // Une botte seule n'aurait pas de sens : l'autre côté suit.
            String twin = Figure.swapSide(hook);
            if ((slot == 2 || slot == 3) && !twin.equals(hook) && keys.contains(twin)) all.add(new Worn(twin, piece(slot, twin)));
            return all;
        }
        String body = first(keys, CHEST, BODY);
        if (body == null && !keys.isEmpty()) body = keys.iterator().next();
        if (body == null) return all;
        switch (slot) {
            case 0, 1 -> all.add(new Worn(hand(keys, slot == 1, body), Piece.ITEM));
            case 2 -> feet(keys).forEach(k -> all.add(new Worn(k, piece(slot, k))));
            case 3 -> {
                tops(keys, LEG).forEach(k -> all.add(new Worn(k, piece(slot, k))));
                if (all.isEmpty()) all.add(new Worn(body, Piece.WAIST));
            }
            case 4 -> {
                all.add(new Worn(body, Piece.BODY));
                tops(keys, ARM).stream().filter(k -> side(k) != 0).forEach(k -> all.add(new Worn(k, side(k) < 0 ? Piece.LEFT_ARM : Piece.RIGHT_ARM)));
            }
            default -> {
                String head = first(keys, HEAD, FACE);
                all.add(new Worn(head == null ? body : head, Piece.HEAD));
            }
        }
        return all;
    }

    /** Vrai pour un corps couché sur au moins trois pattes : ce qui pend dans le dos se pose alors dessus. */
    public static boolean lying(Collection<String> keys) {
        return feet(keys).size() > 2;
    }

    /** Le morceau du corps qui porte une cape ou des ailes. Couché, c'est le plus proche du cou. */
    public static String back(Collection<String> keys) {
        List<Worn> chest = wear(keys, 4, "");
        if (chest.isEmpty()) return null;
        String head = first(keys, HEAD), body = chest.getFirst().key();
        if (head == null || !lying(keys)) return body;
        return keys.stream().filter(k -> head.startsWith(k + "/") && CHEST.matcher(last(k)).find()).max(Comparator.comparingInt(Bones::depth)).orElse(body);
    }

    private static Piece piece(int slot, String key) {
        boolean left = side(key) < 0;
        return switch (slot) {
            case 0, 1 -> Piece.ITEM;
            case 2 -> left ? Piece.LEFT_FOOT : Piece.RIGHT_FOOT;
            case 3 -> left ? Piece.LEFT_LEG : Piece.RIGHT_LEG;
            case 4 -> ARM.matcher(last(key)).find() ? left ? Piece.LEFT_ARM : Piece.RIGHT_ARM : Piece.BODY;
            default -> Piece.HEAD;
        };
    }

    /** Le bout du bras, sinon la gueule, sinon l'aile. */
    private static String hand(Collection<String> keys, boolean left, String body) {
        int side = left ? -1 : 1;
        for (Pattern p : List.of(HAND, ARM)) {
            // Une patte avant est aussi un « paw » : elle ne tient rien si elle est au bout d'une jambe.
            String deep = keys.stream().filter(k -> p.matcher(last(k)).find() && side(k) == side && !under(k, LEG)).max(Comparator.comparingInt(Bones::depth)).orElse(null);
            if (deep != null) return deep;
        }
        String mouth = first(keys, MOUTH, HEAD), wing = keys.stream().filter(k -> WING.matcher(last(k)).find() && side(k) == side).findFirst().orElse(null);
        return left && wing != null ? wing : mouth != null ? mouth : wing != null ? wing : body;
    }

    /** Le pied de chaque jambe, ou son dernier morceau. */
    private static List<String> feet(Collection<String> keys) {
        List<String> all = new ArrayList<>();
        for (String leg : tops(keys, LEG)) {
            List<String> under = keys.stream().filter(k -> k.equals(leg) || k.startsWith(leg + "/")).toList();
            all.add(under.stream().filter(k -> FOOT.matcher(last(k)).find() || HAND.matcher(last(k)).find()).findFirst()
                    .orElseGet(() -> under.stream().filter(k -> LEG.matcher(last(k)).find()).max(Comparator.comparingInt(Bones::depth)).orElse(leg)));
        }
        for (String foot : tops(keys, FOOT)) if (!under(foot, LEG)) all.add(foot);
        return all;
    }

    /** Le premier morceau de chaque membre de ce genre : la cuisse, pas le mollet. */
    private static List<String> tops(Collection<String> keys, Pattern p) {
        return keys.stream().filter(k -> p.matcher(last(k)).find() && !under(k, p)).toList();
    }

    private static boolean under(String key, Pattern p) {
        String[] steps = key.split("/");
        for (int i = 0; i < steps.length - 1; i++) if (p.matcher(steps[i]).find()) return true;
        return false;
    }

    /** Le membre le moins profond qui correspond au premier genre trouvé. */
    private static String first(Collection<String> keys, Pattern... kinds) {
        for (Pattern p : kinds) {
            String found = keys.stream().filter(k -> p.matcher(last(k)).find()).min(Comparator.comparingInt(Bones::depth)).orElse(null);
            if (found != null) return found;
        }
        return null;
    }

    /** -1 à gauche, 1 à droite, 0 au milieu. */
    private static int side(String key) {
        String s = last(key);
        return s.contains("left") || s.matches(".*_l\\d*$") ? -1 : s.contains("right") || s.matches(".*_r\\d*$") ? 1 : 0;
    }

    private static int depth(String key) {
        return (int) key.chars().filter(c -> c == '/').count();
    }

    private static String last(String key) {
        return key.substring(key.lastIndexOf('/') + 1).toLowerCase(java.util.Locale.ROOT);
    }
}
