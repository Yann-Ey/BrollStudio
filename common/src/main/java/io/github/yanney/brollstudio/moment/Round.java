package io.github.yanney.brollstudio.moment;

import io.github.yanney.brollstudio.math.Vec;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Raconte une manche de jeu de meurtre : qui était qui, qui est mort, comment, de la main de qui, et qui a gagné. Ne connaît ni
 * Minecraft ni le mod du jeu. Un nom n'est donné que s'il est sûr : mieux vaut « Mort de Bob » que le mauvais tueur.
 */
public final class Round {
    /** Dans le mod du jeu, chaque cause et chaque rôle commence ainsi ; ses extensions ont leur propre début. */
    public static final String GAME = "wathe:";
    public static final String GUN = GAME + "gun_shot", KNIFE = GAME + "knife_stab", BAT = GAME + "bat_hit", GRENADE = GAME + "grenade";

    /** Les rôles arrivent après le signal du départ. */
    static final int SETTLE = 20;
    /** Le bruit de l'arme et l'argent du tueur arrivent juste après la mort. */
    static final int NAMING = 6;
    private static final int RECENT = 8, ENDING = 10, BACK = 5;
    /** Un corps trouvé si tôt est une mort à laquelle on vient d'assister. */
    private static final int FRESH = 60;

    public enum Side {KILLER, ALONE, INNOCENT}

    /**
     * Un joueur qui a un rôle.
     *
     * @param role l'identifiant de son rôle
     * @param at   où il est, ou {@code null} s'il est trop loin pour être vu
     * @param paid il vient de toucher la prime d'un meurtre
     * @param wild il est en mode psychopathe
     */
    public record Guest(UUID id, String name, String role, Side side, boolean alive, Vec at, boolean paid, boolean wild) {}

    /** @param ago il y a combien de ticks */
    public record News(Kind kind, String name, int ago) {}

    public interface Words {
        /** Rend la clé elle-même quand le texte n'existe pas. */
        String text(String key, Object... args);
    }

    private record Death(Guest victim, int tick, Vec at) {}

    private record Blow(UUID killer, String cause, int tick) {}

    /** @param by le tireur, pour un coup de feu */
    private record Noise(String cause, Vec at, int tick, Guest by) {}

    private final Words words;
    private final UUID me;
    private int clock, number, began, ended = -1;
    private boolean told, over;
    private Map<UUID, Guest> guests = new LinkedHashMap<>();
    private final Map<UUID, Integer> died = new HashMap<>(), risen = new HashMap<>(), paid = new HashMap<>();
    private final Map<UUID, Blow> blows = new HashMap<>();
    private final List<Death> deaths = new ArrayList<>();
    private final List<Noise> noises = new ArrayList<>();
    private final Set<UUID> bodies = new HashSet<>();
    private final List<News> news = new ArrayList<>();
    private int dark = -1, fell = -1;

    public Round(UUID me, Words words) {
        this.me = me;
        this.words = words;
    }

    /** La manche est en cours : rien de ce qu'on sait ne doit encore se voir. */
    public boolean secret() {
        return !guests.isEmpty() && !over;
    }

    /** Ce que le serveur dit d'un coup mortel. Il peut encore être paré : la mort elle-même se voit ensuite. */
    public void blow(UUID victim, UUID killer, String cause) {
        blows.put(victim, new Blow(killer, cause, clock));
    }

    public void noise(String cause, Vec at) {
        if (secret()) noises.add(new Noise(cause, at, clock, cause.equals(GUN) ? only(g -> g.alive && near(g.at, at, 2)) : null));
    }

    public void blackout() {
        if (!secret() || dark >= 0 && clock - dark < 400) return;
        dark = clock;
        add(Kind.ACTION, words.text("brollstudio.round.blackout"), 0);
    }

    /** Un corps que le joueur a sous les yeux. */
    public void body(UUID owner) {
        Guest g = guests.get(owner), self = guests.get(me);
        if (!secret() || !told || g == null || owner.equals(me) || self == null || died.containsKey(me)) return;
        Integer when = died.get(owner);
        if (!bodies.add(owner) || when != null && clock - when < FRESH) return;
        add(Kind.BODY, words.text("brollstudio.round." + (when == null ? "decoy" : "body"), g.name), 0);
    }

    /**
     * À chaque tick.
     *
     * @param active  la manche est lancée et pas encore gagnée
     * @param here    les joueurs qui ont un rôle ; un joueur déconnecté n'y est plus
     * @param winners qui a gagné, déjà lisible, ou {@code null}
     */
    public List<News> tick(boolean active, List<Guest> here, String winners) {
        clock++;
        if (active && ended < 0 && !here.isEmpty()) play(here);
        else if (!guests.isEmpty() && !over) {
            // Le dernier coup et la fin arrivent ensemble.
            if (ended < 0) ended = clock;
            int known = deaths.size();
            fall(here);
            if (deaths.size() > known) fell = clock;
            if (clock - ended >= ENDING) end(winners);
        }
        if (!active && over) reset();
        name(false);
        return drain();
    }

    /** Le joueur quitte la partie. */
    public List<News> leave() {
        if (told && !over) name(true);
        reset();
        return drain();
    }

    private void play(List<Guest> here) {
        if (guests.isEmpty()) {
            number++;
            began = clock;
        }
        if (!told) {
            for (Guest g : here) guests.put(g.id, g);
            if (clock - began < SETTLE) return;
            told = true;
            Guest self = guests.get(me);
            String all = guests.values().stream().filter(g -> !g.id.equals(me)).sorted(Comparator.comparing(Guest::side)).map(this::person).collect(Collectors.joining(", "));
            add(Kind.ROUND, self == null ? words.text("brollstudio.round.start", number, all) : words.text("brollstudio.round.start.me", number, role(self.role), all), SETTLE);
            return;
        }
        for (Guest g : here) {
            Guest was = guests.get(g.id);
            if (was == null || !g.alive || died.containsKey(g.id)) continue;
            if (!was.role.equals(g.role)) add(Kind.ACTION, words.text("brollstudio.round.turned", person(was), role(g.role)), 0);
            if (g.wild && !was.wild) add(Kind.ACTION, words.text("brollstudio.round.wild", person(g)), 0);
        }
        fall(here);
        quiet();
    }

    /** Les morts et les retours à la vie. */
    private void fall(List<Guest> here) {
        for (Guest g : here) {
            Guest was = guests.put(g.id, g);
            if (g.paid) paid.put(g.id, clock);
            if (!told || was == null) continue;
            if (!g.alive) {
                risen.remove(g.id);
                // Mort, il devient spectateur et s'envole : c'est là où il était juste avant qui compte.
                if (died.putIfAbsent(g.id, clock) == null) deaths.add(new Death(was, clock, was.at));
            } else if (died.containsKey(g.id) && ended < 0 && clock - risen.computeIfAbsent(g.id, k -> clock) >= BACK) {
                died.remove(g.id);
                risen.remove(g.id);
                bodies.remove(g.id);
                add(Kind.ACTION, words.text("brollstudio.round.back", person(g)), BACK);
            }
        }
    }

    /** @param all sans attendre ce qui pourrait encore arriver */
    private void name(boolean all) {
        for (Iterator<Death> i = deaths.iterator(); i.hasNext(); ) {
            Death d = i.next();
            if (!all && clock - d.tick < NAMING) continue;
            i.remove();
            tell(d);
        }
    }

    private void tell(Death d) {
        UUID id = d.victim.id;
        Blow b = blows.remove(id);
        if (b != null && d.tick - b.tick > 2 * RECENT) b = null;
        String cause = b == null ? null : b.cause;
        Guest by = b == null ? null : b.killer == null ? null : guests.get(b.killer);
        Noise n = noise(d, cause);
        if (b == null && n != null) {
            cause = n.cause;
            by = n.by != null ? n.by : culprit(d, n.cause);
        }
        noises.remove(n);
        boolean self = id.equals(me), mine = !self && by != null && by.id.equals(me);
        String person = person(d.victim), text = self ? words.text("brollstudio.round.victim") : words.text("brollstudio.round." + (mine ? "murder" : "death"), person);
        if (cause != null && !cause.equals(GAME + "generic")) text += ", " + cause(cause);
        // « Kill : Bob » dit déjà que c'est vous.
        if (by != null && !mine) text += ", " + (by.id.equals(id) ? words.text("brollstudio.round.self") : words.text("brollstudio.round.by", person(by)));
        add(self ? Kind.VICTIM : mine ? Kind.MURDER : Kind.KILL, text, clock - d.tick);
    }

    /** Le bruit de cette mort : celui de l'arme si on la connaît, sinon le plus proche dans le temps, à portée. */
    private Noise noise(Death d, String cause) {
        return noises.stream().filter(n -> Math.abs(n.tick - d.tick) <= RECENT && (cause == null ? heard(n, d.at) : n.cause.equals(cause)))
                .min(Comparator.comparingInt(n -> Math.abs(n.tick - d.tick))).orElse(null);
    }

    private static boolean heard(Noise n, Vec at) {
        return n.cause.equals(GUN) ? at != null : near(at, n.at, n.cause.equals(GRENADE) ? 8 : 4);
    }

    /** Le seul tueur qui vient d'être payé, sinon le seul assez près pour frapper. */
    private Guest culprit(Death d, String cause) {
        Guest rich = only(g -> !g.id.equals(d.victim.id) && paid.containsKey(g.id) && Math.abs(paid.get(g.id) - d.tick) <= RECENT);
        if (rich != null || cause.equals(GRENADE)) return rich;
        return only(g -> !g.id.equals(d.victim.id) && g.alive && g.side == Side.KILLER && near(g.at, d.at, 4));
    }

    /** Un tir ou une grenade qui n'a tué personne. */
    private void quiet() {
        for (Iterator<Noise> i = noises.iterator(); i.hasNext(); ) {
            Noise n = i.next();
            // Au-delà, plus aucune mort ne peut encore le réclamer.
            if (clock - n.tick <= 2 * RECENT + NAMING) continue;
            i.remove();
            String key = "brollstudio.round." + (n.cause.equals(GRENADE) ? "grenade" : "shot");
            if (n.cause.equals(GRENADE) || n.by == null && n.cause.equals(GUN)) add(Kind.ACTION, words.text(key), clock - n.tick);
            else if (n.cause.equals(GUN)) add(Kind.ACTION, words.text(key + ".by", person(n.by)), clock - n.tick);
        }
    }

    private void end(String winners) {
        name(true);
        if (told) {
            String alive = guests.values().stream().filter(g -> !died.containsKey(g.id)).map(this::person).collect(Collectors.joining(", "));
            String who = winners == null ? words.text("brollstudio.round.nobody") : winners;
            add(Kind.ROUND, alive.isEmpty() ? words.text("brollstudio.round.end.none", number, who) : words.text("brollstudio.round.end", number, who, alive), clock - Math.max(ended, fell));
        }
        over = true;
    }

    private void reset() {
        guests = new LinkedHashMap<>();
        told = over = false;
        ended = dark = fell = -1;
        died.clear();
        risen.clear();
        paid.clear();
        blows.clear();
        deaths.clear();
        noises.clear();
        bodies.clear();
    }

    private void add(Kind kind, String name, int ago) {
        news.add(new News(kind, name, ago));
    }

    private List<News> drain() {
        List<News> out = List.copyOf(news);
        news.clear();
        return out;
    }

    private Guest only(java.util.function.Predicate<Guest> test) {
        List<Guest> all = guests.values().stream().filter(test).toList();
        return all.size() == 1 ? all.getFirst() : null;
    }

    private static boolean near(Vec a, Vec b, double blocks) {
        return a != null && b != null && a.sub(b).length() <= blocks;
    }

    private String person(Guest g) {
        return words.text("brollstudio.round.person", g.name, role(g.role));
    }

    private String role(String id) {
        return word(id, "brollstudio.role.", "announcement.role.");
    }

    private String cause(String id) {
        return word(id, "brollstudio.cause.", "death_reason.");
    }

    /** Nos mots s'il y en a, sinon ceux du jeu et de ses extensions, sinon l'identifiant rendu lisible. */
    private String word(String id, String ours, String theirs) {
        return word(words, id, ours, theirs);
    }

    static String word(Words words, String id, String ours, String theirs) {
        String path = id.substring(id.indexOf(':') + 1);
        for (String key : new String[]{ours + path, theirs + id.replace(':', '.'), theirs + path}) {
            String found = words.text(key);
            if (!found.equals(key)) return Moments.clean(found).replaceAll("[.!]+$", "");
        }
        return path.replace('_', ' ').toLowerCase(Locale.ROOT);
    }

    /** Le camp gagnant. @param id celui d'un rôle qui gagne seul, ou {@code null} */
    public static String winners(Words words, String camp, String id) {
        if (id != null) return words.text("brollstudio.round.wins", word(words, id, "brollstudio.role.", "announcement.role."));
        String key = "brollstudio.round.win." + camp.toLowerCase(Locale.ROOT), found = words.text(key);
        return found.equals(key) ? null : found;
    }
}
