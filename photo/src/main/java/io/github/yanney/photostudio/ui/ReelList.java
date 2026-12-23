package io.github.yanney.photostudio.ui;

import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.Reels;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Highlight;
import io.github.yanney.photostudio.model.Names;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.Reel;

import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Les temps forts des parties filmées : un clic ouvre le replay à cet instant, avec sa scène déjà montée. */
final class ReelList {
    /** La largeur d'une image, à peu près, et la hauteur de son nom. */
    private static final int WIDE = 122, LABEL = 13;
    private static final int VEIL = 0xB0141119;

    private final Editor e;
    private final Studio studio;
    private final Reels reels;
    private final Kit k;
    private String search = "";
    private Highlight.Sort sort = Highlight.Sort.ALL;
    /** Les parties que le joueur a dépliées ou repliées lui-même. */
    private final Map<String, Boolean> unfolded = new HashMap<>();
    private final Map<Reel, Reel.Check> checks = new IdentityHashMap<>();
    /** Le nom de chaque Pokémon, et son rôle. */
    private Map<String, String> species;
    private final Map<String, String> stars = new HashMap<>();
    /** Où aller, dès que le joueur veut bien quitter son monde. */
    private Runnable asked;

    ReelList(Editor e) {
        this.e = e;
        this.studio = e.studio;
        this.reels = studio.reels;
        this.k = e.kit;
    }

    void draw(Rows r) {
        if (!studio.game.replays()) {
            r.text(e.t("reels.flashback"));
            return;
        }
        PhotoScene.Take now = reels.here();
        if (now != null) now(r, now);
        List<Reel> all = reels.all();
        if (all == null || all.isEmpty()) {
            r.text(e.t(all == null ? "album.soon" : "reels.none"));
            return;
        }
        search = r.field("reels.search", null, search, e.t("search"));
        sorts(r);
        r.text(e.t("reels.hint"));
        String here = studio.game.replay(), wanted = Names.plain(search).trim();
        boolean first = true;
        for (Reel reel : all.stream().sorted(Comparator.comparing((Reel o) -> !o.id().equals(here))).toList()) {
            String title = title(reel), about = Names.plain(title + " " + reel.profile());
            List<Highlight> found = reel.highlights().stream().filter(h -> sort == Highlight.Sort.ALL || h.kind().sort == sort)
                    .filter(h -> about.contains(wanted) || Names.plain(h.name()).contains(wanted)).toList();
            if (found.isEmpty()) continue;
            // La plus récente est dépliée, et une recherche montre tout ce qu'elle a trouvé.
            boolean open = unfolded.getOrDefault(reel.id(), first || !wanted.isEmpty() || sort != Highlight.Sort.ALL);
            first = false;
            if (r.fold(Sign.FILM, title, String.valueOf(found.size()), open)) unfolded.put(reel.id(), !open);
            if (open) reel(r, reel, found);
        }
        if (first) r.text(e.t("reels.lost"));
    }

    /** Le temps fort que montre la scène : l'instant, l'angle, et les passants. */
    private void now(Rows r, PhotoScene.Take t) {
        r.title((t.name.isBlank() ? e.t("reels.mark") : t.name) + ", " + time(t.shot));
        if (reels.reachable()) {
            int by = r.buttons(-1, new Sign[] {Sign.LEFT, Sign.RIGHT}, e.t("reels.before"), e.t("reels.after"));
            if (by >= 0) reels.again(by == 0 ? -Reels.SECOND : Reels.SECOND);
            int hit = r.buttons(-1, new Sign[] {Sign.CAMERA, Sign.RESET}, e.t("reels.angle"), e.t("reels.again"));
            if (hit == 0) reels.turn();
            if (hit == 1) reels.again(0);
        }
        int extras = reels.extras();
        boolean shown = extras > 0 && reels.crowded();
        if (extras > 0 && r.check(e.t("reels.extras", extras), shown) != shown) reels.extras(!shown);
        r.gap(4);
    }

    private void sorts(Rows r) {
        Highlight.Sort[] all = Highlight.Sort.values();
        int row = r.w > 3 * WIDE ? all.length : all.length / 2;
        for (int from = 0; from < all.length; from += row) {
            String[] names = new String[row];
            for (int i = 0; i < row; i++) names[i] = e.t("reels.sort." + all[from + i].id());
            int hit = r.buttons(sort.ordinal() - from, names);
            if (hit >= 0) sort = all[from + hit];
        }
    }

    private void reel(Rows r, Reel reel, List<Highlight> found) {
        Reel.Check check = checks.computeIfAbsent(reel, o -> o.check(studio.game.installed()));
        if (!reel.profile().isEmpty()) r.text(e.t("reels.profile", reel.profile()));
        if (check.state() != Reel.State.READY) r.text(e.t(check.state() == Reel.State.WRONG ? "reels.wrong" : "reels.risky", String.join(", ", check.mods())));
        int columns = Math.max(2, r.w / WIDE), high = (r.w / columns - 2) * 9 / 16;
        boolean able = check.state() != Reel.State.WRONG;
        r.tiles(columns, high + LABEL, found.size(), (i, x, y, w) -> tile(reel, found.get(i), able, x, y, w, high));
        r.gap(3);
    }

    private void tile(Reel reel, Highlight h, boolean able, int x, int y, int w, int high) {
        String name = h.name().isBlank() ? e.t("reels.mark") : h.name(), time = time(h.tick());
        boolean hover = able && k.over(x, y, w, high + LABEL), now = reels.at(reel, h);
        k.c.fill(x, y, x + w, y + high + LABEL, now ? k.accent : hover ? Kit.HOVER : Kit.LIFT);
        if (studio.game.picture(reels.picture(reel, h), null, x + 1, y + 1, w - 2, high) != Game.Shown.YES) {
            k.c.fill(x + 1, y + 1, x + w - 1, y + high, Kit.WELL);
            String star = star(h);
            if (star.isEmpty()) sign(h).large(k.c, x, y, w, high, Kit.mix(Kit.WELL, k.accent, hover ? .8f : .5f));
            else studio.game.icon(star, x + (w - high) / 2, y, high);
        }
        k.c.raise();
        if (!able) k.c.fill(x, y, x + w, y + high, VEIL);
        int wide = k.c.textWidth(time) + 6;
        k.c.fill(x + w - wide - 2, y + high - 12, x + w - 2, y + high - 1, VEIL);
        k.c.text(time, x + w - wide + 1, y + high - 10, able ? Kit.TEXT : Kit.OFF);
        k.c.lower();
        k.centered(k.fit(name, w - 4), x + w / 2, y + high + 3, now ? Kit.WELL : able ? Kit.TEXT : Kit.OFF);
        if (hover) k.tip(name + ", " + time);
        if (!able || !k.hit(x, y, w, high + LABEL)) return;
        asked = () -> reels.visit(reel, h);
        if (studio.game.playing()) e.window(Editor.Window.LEAVE);
        else go();
    }

    /** Le joueur est d'accord. */
    void go() {
        asked.run();
    }

    private String title(Reel reel) {
        String when = reel.when().format(DateTimeFormatter.ofPattern(e.t("album.date")));
        return reel.title().isBlank() ? when : when + "  " + reel.title();
    }

    /** L'instant dans la partie, comme sur une vidéo. */
    private static String time(int tick) {
        int s = tick / Reels.SECOND;
        return s < 3600 ? String.format("%d:%02d", s / 60, s % 60) : String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    private static Sign sign(Highlight h) {
        return switch (h.kind().sort) {
            case RARE -> Sign.STAR;
            case BALLS -> Sign.BALL;
            case FIGHTS -> Sign.SWORD;
            case FAILS -> Sign.SKULL;
            default -> Sign.FLAG;
        };
    }

    /** Le Pokémon dont parle ce temps fort, vide s'il n'y en a pas. */
    private String star(Highlight h) {
        if (species == null) {
            species = new HashMap<>();
            for (String role : studio.game.catalog(Figure.POKEMON)) species.putIfAbsent(Names.plain(studio.game.roleName(role)), role);
        }
        return stars.computeIfAbsent(h.name(), name -> {
            String role = Names.within(name, species);
            return role.isEmpty() || h.kind() != Highlight.Kind.SHINY ? role : role + " shiny";
        });
    }
}
