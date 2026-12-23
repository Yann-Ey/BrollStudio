package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Vec;

import java.util.List;
import java.util.Locale;

/**
 * Un temps fort d'une partie filmée, et l'instant où l'arrêter pour en faire une photo.
 * @param tick son repère
 * @param shot l'instant de la photo : un peu avant une capture, un peu après l'arrivée d'un shiny
 * @param star où est celui qu'on filme à cet instant, ou {@code null} si on ne le sait pas
 * @param team où sont les Pokémon d'un combat à cet instant
 */
public record Highlight(Kind kind, String name, int tick, int shot, Vec star, List<Vec> team) {
    /** Les mêmes noms que dans le mod B-roll. {@link #MARK} : un repère posé à la main dans Flashback. */
    public enum Kind {
        SHINY(Sort.RARE), LEGENDARY(Sort.RARE), CAPTURE(Sort.BALLS), MISS(Sort.BALLS), BATTLE(Sort.FIGHTS), KO(Sort.FIGHTS), DEATH(Sort.FAILS), FALL(Sort.FAILS),
        DIMENSION(Sort.OTHERS), ADVANCEMENT(Sort.OTHERS), CRAFT(Sort.OTHERS), MOMENT(Sort.OTHERS), KEEP(Sort.OTHERS), MARK(Sort.OTHERS);

        public final Sort sort;

        Kind(Sort sort) {
            this.sort = sort;
        }

        /** @return {@code null} pour ce qui ne fait pas une photo, comme un passage à couper */
        static Kind of(String name) {
            for (Kind k : values()) if (k != MARK && k.name().equals(name)) return k;
            return null;
        }

        /** Vrai si l'on doit voir deux camps : ceux qui se battent, et leurs dresseurs. */
        public boolean fight() {
            return sort == Sort.FIGHTS;
        }
    }

    /** Les familles qu'on peut montrer seules dans la liste. */
    public enum Sort {
        ALL, RARE, BALLS, FIGHTS, FAILS, OTHERS;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final int SECOND = 20;
    /**
     * De la Ball qui touche le Pokémon à la capture : entre 6,5 et 9,5 secondes, selon sa chute et ses secousses. Il y rétrécit presque tout
     * de suite. Neuf secondes avant, il est encore entier, et la Ball vole, le touche ou va partir.
     */
    private static final int CATCH = 9 * SECOND;

    /** Ce que le joueur avait sous les yeux à cet instant. @param other ce qu'il regardait, ou {@code null} */
    record Glance(int tick, Vec eye, Vec other) {
        double apart() {
            return other == null ? 0 : other.sub(eye).length();
        }
    }

    /** Un combat à cet instant. @param foe un Pokémon d'en face, ou {@code null}, @param both vrai si les deux camps sont sur le terrain */
    record Round(int tick, Vec foe, boolean both, List<Vec> team) {}

    /** @param from et {@code to} le passage qui va avec, ou -1 */
    static Highlight of(Kind kind, String name, int tick, int from, int to, List<Glance> glances, List<Round> rounds, int last) {
        int shot = switch (kind) {
            case SHINY, LEGENDARY -> glances.stream().filter(g -> g.tick >= tick && g.tick <= tick + 5 * SECOND && g.apart() >= 3 && g.apart() <= 14).mapToInt(Glance::tick).findFirst().orElse(tick + SECOND / 2);
            case CAPTURE -> tick - CATCH;
            case BATTLE -> fight(from < 0 ? 0 : from, to < 0 ? tick : to, rounds, tick - 3 * SECOND);
            case KO -> rounds.stream().filter(r -> r.both && r.tick < tick - SECOND / 2 && r.tick >= tick - 30 * SECOND).mapToInt(Round::tick).max().orElse(tick - SECOND);
            case DEATH -> tick - SECOND / 2;
            // Avec le nom d'un Pokémon, il vient de sortir de sa Ball. Sans, elle n'a rien touché, et elle vole encore.
            case MISS -> name.contains(" : ") ? tick + SECOND / 2 : tick - SECOND;
            case KEEP -> from < 0 ? tick : (from + to) / 2;
            // Le temps que le nouvel endroit se charge.
            case DIMENSION -> tick + 2 * SECOND;
            default -> tick;
        };
        shot = Math.clamp(shot, 1, Math.max(1, last - 1));
        Round round = round(kind, shot, rounds);
        return new Highlight(kind, name, tick, shot, round != null && round.foe != null ? round.foe : star(shot, glances), round == null ? List.of() : round.team);
    }

    /** Deux secondes après l'entrée des deux camps, si personne n'est déjà sorti : tout le monde est debout, à sa place. */
    private static int fight(int from, int to, List<Round> rounds, int usual) {
        List<Round> both = rounds.stream().filter(r -> r.both && r.tick >= from && r.tick <= to).toList();
        if (both.isEmpty()) return Math.max(from, usual);
        int first = both.getFirst().tick;
        return both.stream().mapToInt(Round::tick).filter(t -> t >= first + 2 * SECOND && t <= first + 6 * SECOND).findFirst().orElse(first);
    }

    /** Le combat au plus près de cet instant. */
    private static Round round(Kind kind, int shot, List<Round> rounds) {
        Round near = null;
        if (kind.fight()) for (Round r : rounds) if (Math.abs(r.tick - shot) <= SECOND && (near == null || Math.abs(r.tick - shot) < Math.abs(near.tick - shot))) near = r;
        return near;
    }

    private static Vec star(int shot, List<Glance> glances) {
        Glance near = null;
        for (Glance g : glances) if (g.other != null && Math.abs(g.tick - shot) <= SECOND && (near == null || Math.abs(g.tick - shot) < Math.abs(near.tick - shot))) near = g;
        return near == null ? null : near.other;
    }

    /** Le même temps fort, photographié un peu avant ou un peu après. */
    public Highlight at(int shot) {
        return new Highlight(kind, name, tick, shot, star, team);
    }
}
