package io.github.yanney.photostudio.model;

import java.util.Map;
import java.util.TreeMap;

/** Un personnage ou un accessoire de la scène. C'est cet objet qui est enregistré ; l'entité du jeu n'en est que l'image. */
public final class Figure {
    public static final String PLAYER = "player:", POKEMON = "pokemon:", MOB = "mob:";
    /** Accessoires : ils n'ont ni membres ni équipement. */
    public static final String BLOCK = "block:", ITEM = "item:", ENTITY = "entity:", IMAGE = "image:", STRUCTURE = "structure:", PARTICLE = "particle:";
    /** Un modèle Blockbench : un accessoire, mais avec des membres. */
    public static final String MODEL = "model:";
    /** Un écran posé dans le monde, qui montre une vue gardée : {@code screen:1} pour la première. */
    public static final String SCREEN = "screen:";
    /** Une attaque de Cobblemon avec ses vraies particules : {@code attack:flamethrower}. */
    public static final String ATTACK = "attack:";
    /** Le début du nom des coups sans effet propre, un par type : {@code attack:impact_fire}. */
    public static final String IMPACT = "impact_";
    /** Le début du nom des effets que le studio pose sur quelqu'un, sans attaque : {@code attack:effect_shiny}. */
    public static final String EFFECT = "effect_";
    /** Une Poké Ball, dans l'état donné par {@link #stance} : {@code ball:great_ball}. */
    public static final String BALL = "ball:";
    /** Pour {@link #to} : l'attaque vise un point fixe. */
    public static final int SPOT = -1;
    /** Le dossier des objets du joueur, et le début de leur nom : {@code objets/epee.png}. */
    public static final String TRINKETS = "objets/";
    public static final int GEAR = 6;
    /** Avec une couleur, dit que le contour est allumé : le noir vaut zéro. */
    public static final int LIT = 0x1000000;
    public static final String NO_CAPE = "-";
    public static final int MOST = 400;
    /** Une attaque ou un effet peut lancer ses particules plusieurs fois, pas plus. */
    public static final int DENSE = 10;

    public int id;
    /** {@code player:Pseudo skin=fichier}, {@code pokemon:pikachu shiny}, {@code mob:creeper}, {@code block:lantern[hanging=true]}. */
    public String role = PLAYER;
    /** L'apparence d'un être d'un autre mod vu dans le monde, un dresseur par exemple. Vide : celle qu'il a d'habitude. */
    public String guise = "";
    public double x, y, z;
    public float yaw, scale = 1;
    /** La tête, par rapport au corps. */
    public float headYaw, headPitch;
    public float leanForward, leanSide;
    /** Fissures d'un bloc ou d'une construction, de 0 (intact) à 10 (presque cassé). */
    public int cracks;
    public Map<String, Limb> limbs = new TreeMap<>();
    /** Main droite, main gauche, bottes, jambières, plastron, casque. */
    public String[] gear = blank();
    /** Pose de Cobblemon, ou CROUCHING pour un joueur accroupi. Vide : pose normale. */
    public String stance = "";
    /** Le moment de l'animation où le personnage est arrêté, en secondes. */
    public float moment;
    /** Force des pas de l'animation de marche. */
    public float stride;
    public boolean alive, hidden, named, bright, baby, using, burning, shadeless;
    /** Contour lumineux : 0 pour aucun, sinon {@link #LIT} et une couleur 0xRRGGBB. */
    public int glow;
    /** Largeur, hauteur et épaisseur, en plus de la taille. */
    public float wide = 1, tall = 1, deep = 1;
    /** Le nom au-dessus de la tête. Vide : celui du jeu. */
    public String tag = "";
    public int tagColor = 0xFFFFFF;
    /** L'image du feu où les flammes s'arrêtent, de 0 à 31. */
    public int fire;
    /** Reste posé au sol quand on le déplace. */
    public boolean falls;
    /** Une image du dossier {@code textures} à la place de celle d'un Pokémon ou d'un mob. Vide : la sienne. */
    public String coat = "";
    /** Pour une créature sans corps humain : le membre qui porte chaque pièce d'équipement. Vide : le plus logique. */
    public String[] hooks = blank();
    /** Couleur posée par-dessus celles du personnage ou de l'accessoire, 0xRRGGBB. Noir : une silhouette. */
    public int tint = 0xFFFFFF;
    /** Nombre de particules, et la place qu'elles prennent en blocs. Pour une attaque : combien de fois les siennes partent. */
    public int count = 1;
    public float spread = 1;
    /** Une image ou une particule qui reste face à la caméra. */
    public boolean facing;
    /** 1 : normal, vers 0 : de plus en plus transparent. */
    public float opacity = 1;
    /** L'éclair blanc d'un Creeper qui gonfle, de 0 à 1. */
    public float flash;
    /** Rouge, comme juste après un coup. */
    public boolean hurt;
    /** À quel point l'arc ou l'arbalète est tendu, de 0 à 1, quand l'objet est utilisé. */
    public float draw = 1;
    /** Cape d'un joueur. Vide : celle de son compte, {@link #NO_CAPE} : aucune, sinon une image du dossier {@code capes}. */
    public String cape = "";
    /** Cape soulevée par le vent, de 0 à 1, et penchée sur le côté, de -1 à 1. */
    public float capeLift, capeSway;
    /** Élytres : 0 pliées, 1 grandes ouvertes. */
    public float wings;
    /** Couvercle d'un coffre ou d'une boîte, de 0 à 1. */
    public float open;
    /** Animation de Cobblemon jouée par-dessus la pose : cri, attaque… Vide : aucune. */
    public String action = "";
    /** Qui lance cette attaque : son numéro, ou 0 pour personne. Elle part alors de sa propre place. */
    public int from;
    /** Qui elle vise : son numéro, 0 pour droit devant à {@link #reach} blocs, ou {@link #SPOT} pour un point fixe. */
    public int to;
    public double aimX, aimY, aimZ;
    public float reach = 6;
    /** Les particules d'une attaque partent au hasard. Un même numéro donne toujours le même hasard. */
    public int seed;
    /** Celui qui lance une attaque et celui qui la reçoit jouent son animation. */
    public boolean acted = true;
    /** L'attaque montre aussi ce qui se passe sur sa cible. */
    public boolean impact = true;
    /**
     * La place qu'il garde quand un autre prend son rôle : sa hauteur et sa largeur en blocs, et la taille {@link #scale} qui les lui
     * donne. {@code null} : celui qui le remplace vient avec sa propre taille.
     */
    public float[] room;
    /** L'expression dessinée sur le visage d'un joueur, ou {@code null} pour celui de son skin. */
    public Face face;

    private static String[] blank() {
        return new String[] {"", "", "", "", "", ""};
    }

    public boolean isPlayer() {
        return role.startsWith(PLAYER);
    }

    public boolean isPokemon() {
        return role.startsWith(POKEMON);
    }

    public boolean isMob() {
        return role.startsWith(MOB);
    }

    /** Vrai pour ce qui est dessiné par le studio et n'est pas une créature du jeu. */
    public boolean isProp() {
        return !isPlayer() && !isPokemon() && !isMob() && !isBall() && !role.startsWith(ENTITY);
    }

    /** Vrai pour ce qui a une tête, une main et un équipement. */
    public boolean isBody() {
        return isPlayer() || isPokemon() || isMob();
    }

    public boolean isModel() {
        return role.startsWith(MODEL);
    }

    public boolean isAttack() {
        return role.startsWith(ATTACK);
    }

    /** Vrai pour une attaque qui ne montre que le coup reçu : elle se règle sur celui qui le prend. */
    public boolean isImpact() {
        return role.startsWith(ATTACK + IMPACT);
    }

    /** Combien de fois une attaque lance ses particules. */
    public int density() {
        return Math.clamp(count, 1, DENSE);
    }

    public boolean isBall() {
        return role.startsWith(BALL);
    }

    /** Vrai pour ce qui applique déjà sa couleur en se dessinant. */
    public boolean dyesItself() {
        return isModel() || isAttack() || role.startsWith(IMAGE) || role.startsWith(PARTICLE);
    }

    /** Vrai pour ce qui a des membres. */
    public boolean bends() {
        return isBody() || isModel();
    }

    /** Le numéro de la vue montrée par un écran, à partir de 1, ou 0. */
    public int watches() {
        return role.startsWith(SCREEN) && subject().matches("\\d{1,4}") ? Integer.parseInt(subject()) : 0;
    }

    public String kind() {
        return role.substring(0, role.indexOf(':') + 1);
    }

    /** Ce qui suit le type : pseudo, espèce ou nom du mob. */
    public String subject() {
        return role.substring(role.indexOf(':') + 1);
    }

    /** Un nom lisible, pour la liste et les fichiers. */
    public String title() {
        String s = subject().trim().replaceFirst("(^| )skin=.*", "").replaceFirst("[\\[{].*", "").replaceFirst("^(minecraft|cobblemon):", "").replaceFirst("(?i)\\.(png|jpe?g|nbt|schem|litematic|bbmodel|geo\\.json)$", "");
        if (s.startsWith(TRINKETS)) s = s.substring(TRINKETS.length());
        // « village/plains/houses/plains_small_house_1 » : la fin suffit.
        if (role.startsWith(STRUCTURE)) s = s.substring(s.lastIndexOf('/') + 1);
        if (isPokemon()) {
            int space = s.indexOf(' ');
            if (space > 0) s = s.substring(0, space);
        }
        if (!isPlayer()) s = s.replace('_', ' ');
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public Limb limb(String part) {
        Limb l = limbs.get(part);
        return l == null ? new Limb() : l;
    }

    /** Range un membre ; un membre remis à zéro disparaît du fichier. */
    public void limb(String part, Limb limb) {
        if (limb.neutral()) limbs.remove(part);
        else limbs.put(part, limb);
    }

    /** La même pose vue dans un miroir : gauche et droite échangées. */
    public void mirror() {
        Map<String, Limb> flipped = new TreeMap<>();
        limbs.forEach((part, limb) -> flipped.put(swapSide(part), limb.mirrored()));
        limbs = flipped;
        headYaw = -headYaw;
        leanSide = -leanSide;
        String main = gear[0];
        gear[0] = gear[1];
        gear[1] = main;
        if (face != null) face = face.mirrored();
    }

    /** Le personnage tel qu'il était : à comparer plus tard avec {@link #follow}. */
    public Figure snapshot() {
        return PhotoScene.twin(this);
    }

    /**
     * Refait sur celui-ci ce qui vient de changer sur un autre. Les places, les directions et les tailles gardent leur
     * écart ; le reste est recopié.
     */
    public void follow(Figure before, Figure after) {
        x += after.x - before.x;
        y += after.y - before.y;
        z += after.z - before.z;
        yaw += after.yaw - before.yaw;
        scale = Math.clamp(scale * after.scale / before.scale, .1f, 16);
        headYaw = Math.clamp(headYaw + after.headYaw - before.headYaw, -90, 90);
        headPitch = Math.clamp(headPitch + after.headPitch - before.headPitch, -90, 90);
        leanForward += after.leanForward - before.leanForward;
        leanSide += after.leanSide - before.leanSide;
        if (!after.limbs.equals(before.limbs) && bends()) {
            java.util.Set<String> parts = new java.util.TreeSet<>(before.limbs.keySet());
            parts.addAll(after.limbs.keySet());
            for (String part : parts) if (!after.limb(part).equals(before.limb(part))) limb(part, after.limb(part).copy());
        }
        for (int i = 0; i < GEAR; i++) if (!after.gear[i].equals(before.gear[i])) gear[i] = after.gear[i];
        // Une attitude de Pokémon n'a pas de sens pour un joueur.
        if (kind().equals(after.kind())) {
            for (int i = 0; i < GEAR; i++) if (!after.hooks[i].equals(before.hooks[i])) hooks[i] = after.hooks[i];
            if (!after.stance.equals(before.stance)) stance = after.stance;
            if (!after.action.equals(before.action)) action = after.action;
            if (after.from != before.from) from = after.from;
            if (after.to != before.to) to = after.to;
            if (after.aimX != before.aimX || after.aimY != before.aimY || after.aimZ != before.aimZ) {
                aimX = after.aimX;
                aimY = after.aimY;
                aimZ = after.aimZ;
            }
            if (after.reach != before.reach) reach = after.reach;
            if (after.seed != before.seed) seed = after.seed;
            acted = after.acted != before.acted ? after.acted : acted;
            impact = after.impact != before.impact ? after.impact : impact;
        }
        if (after.face == null && before.face != null) {
            face = null;
        } else if (after.face != null) {
            Face now = face == null ? new Face() : face.copy();
            now.follow(before.face == null ? new Face() : before.face, after.face);
            face = now.equals(new Face()) ? null : now;
        }
        if (after.moment != before.moment) moment = after.moment;
        if (after.stride != before.stride) stride = after.stride;
        if (after.glow != before.glow) glow = after.glow;
        if (after.wide != before.wide) wide = after.wide;
        if (after.tall != before.tall) tall = after.tall;
        if (after.deep != before.deep) deep = after.deep;
        if (!after.tag.equals(before.tag)) tag = after.tag;
        if (after.tagColor != before.tagColor) tagColor = after.tagColor;
        if (after.fire != before.fire) fire = after.fire;
        if (!after.coat.equals(before.coat)) coat = after.coat;
        falls = after.falls != before.falls ? after.falls : falls;
        if (after.tint != before.tint) tint = after.tint;
        if (after.count != before.count) count = after.count;
        if (after.cracks != before.cracks) cracks = after.cracks;
        if (after.spread != before.spread) spread = after.spread;
        if (after.open != before.open) open = after.open;
        if (after.opacity != before.opacity) opacity = after.opacity;
        if (after.flash != before.flash) flash = after.flash;
        if (after.draw != before.draw) draw = after.draw;
        if (!after.cape.equals(before.cape)) cape = after.cape;
        if (after.capeLift != before.capeLift) capeLift = after.capeLift;
        if (after.capeSway != before.capeSway) capeSway = after.capeSway;
        if (after.wings != before.wings) wings = after.wings;
        hurt = after.hurt != before.hurt ? after.hurt : hurt;
        alive = after.alive != before.alive ? after.alive : alive;
        hidden = after.hidden != before.hidden ? after.hidden : hidden;
        named = after.named != before.named ? after.named : named;
        bright = after.bright != before.bright ? after.bright : bright;
        baby = after.baby != before.baby ? after.baby : baby;
        using = after.using != before.using ? after.using : using;
        burning = after.burning != before.burning ? after.burning : burning;
        shadeless = after.shadeless != before.shadeless ? after.shadeless : shadeless;
        facing = after.facing != before.facing ? after.facing : facing;
    }

    static String swapSide(String part) {
        String[] steps = part.split("/", -1);
        for (int i = 0; i < steps.length; i++) {
            String s = steps[i];
            if (s.contains("left")) s = s.replace("left", "right");
            else if (s.contains("right")) s = s.replace("right", "left");
            steps[i] = s;
        }
        return String.join("/", steps);
    }
}
