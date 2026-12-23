package io.github.yanney.photostudio;

import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Fit;
import io.github.yanney.photostudio.model.Highlight;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.Reel;
import io.github.yanney.photostudio.model.Scout;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Les parties filmées par Flashback, et la scène prête de chacun de leurs temps forts. */
public final class Reels {
    /** Le dossier de ces scènes. Elles ne se mêlent pas à celles que le joueur a gardées lui-même. */
    static final String KIND = "temps-forts";
    /** Entre deux regards sur les dossiers des parties, en millisecondes. */
    private static final long LOOKING = 3000;
    public static final int SECOND = 20;
    /** Le visage du sujet compte un peu plus que les autres. */
    private static final double STAR = 1.3;

    private final Studio studio;
    private final Game game;
    /** Les parties qui ont un temps fort, la plus récente d'abord ; {@code null} tant qu'on n'a pas regardé. */
    private volatile List<Reel> all;
    private Map<String, Reel> known = Map.of();
    private CompletableFuture<?> looking = CompletableFuture.completedFuture(null);
    private long lookedAt;
    /** Une scène vient d'arriver : le studio s'ouvre sur elle. */
    public boolean landed;

    Reels(Studio studio) {
        this.studio = studio;
        this.game = studio.game;
    }

    /**
     * Vrai si c'est le menu d'un autre mod. Un replay rejoue les messages qui en ont ouvert un pendant la partie, comme le choix du starter
     * ou un combat : il passerait devant le studio. Les écrans du jeu et ceux de Flashback servent à ouvrir et à fermer le replay.
     */
    public static boolean intrudes(String screen) {
        return !screen.startsWith("net.minecraft.") && !screen.startsWith("com.moulberry.flashback.");
    }

    /** Les dossiers sont relus à côté : le jeu ne s'arrête pas. */
    public List<Reel> all() {
        long now = System.currentTimeMillis();
        if (now - lookedAt > LOOKING && looking.isDone()) {
            lookedAt = now;
            looking = CompletableFuture.runAsync(this::look);
        }
        return all;
    }

    private void look() {
        Map<String, Reel> found = new LinkedHashMap<>();
        List<Path> profiles = game.profiles();
        for (int i = 0; i < profiles.size(); i++) found.putAll(Reel.read(profiles.get(i), i == 0 ? "" : profiles.get(i).getFileName().toString(), known));
        known = found;
        Map<String, Reel> kept = new LinkedHashMap<>();
        // La même partie recopiée dans un autre profil ne compte qu'une fois : celle d'ici.
        for (Reel r : found.values()) if (!r.highlights().isEmpty()) kept.putIfAbsent(r.id(), r);
        all = kept.values().stream().sorted(Comparator.comparing(Reel::when).reversed()).toList();
    }

    private Reel find(String id) {
        List<Reel> now = all;
        return now == null ? null : now.stream().filter(r -> r.id().equals(id)).findFirst().orElse(null);
    }

    /** La petite image de ce temps fort. */
    public Path picture(Reel r, Highlight h) {
        return studio.small(KIND, r.key(h));
    }

    /** Vrai si sa scène a déjà été montée. */
    public boolean made(Reel r, Highlight h) {
        return Files.exists(studio.file(KIND, r.key(h)));
    }

    /** Le temps fort que montre la scène, ou {@code null}. */
    public PhotoScene.Take take() {
        return studio.scene.take;
    }

    /** Le même, seulement si l'on est dans son replay : au menu principal, la dernière scène n'a plus rien autour d'elle. */
    public PhotoScene.Take here() {
        return take() != null && game.replay().equals(take().reel) ? take() : null;
    }

    /** Vrai si c'est lui que l'on regarde. */
    public boolean at(Reel r, Highlight h) {
        PhotoScene.Take now = here();
        return now != null && now.key().equals(r.key(h));
    }

    /** Vrai si l'on peut retourner à l'instant de la scène : sa partie est toujours là. */
    public boolean reachable() {
        return take() != null && find(take().reel) != null;
    }

    // S'y rendre

    /** Va dans le replay à cet instant, et y monte la scène : celle qu'on avait laissée, sinon une nouvelle. */
    public void visit(Reel r, Highlight h) {
        // On y est déjà.
        if (at(r, h)) return;
        PhotoScene kept = Studio.read(studio.file(KIND, r.key(h)));
        int shot = kept != null && kept.take != null ? kept.take.shot : h.shot();
        String aside = studio.putAside();
        game.travel(r, shot, h.name(), () -> {
            landed = true;
            if (!aside.isEmpty()) studio.notice = game.text("photostudio.reels.aside", aside);
            if (kept == null) mount(r, h.at(shot), null);
            else {
                if (kept.take == null) kept.take = take(r, h, shot);
                studio.mount(kept, false);
            }
        });
    }

    /** Refait la scène depuis le replay, à cet instant ou un peu à côté. @param by en ticks */
    public void again(int by) {
        PhotoScene.Take now = take();
        Reel r = now == null ? null : find(now.reel);
        if (r == null) return;
        Highlight h = r.highlights().stream().filter(o -> o.tick() == now.tick).findFirst().orElse(null);
        if (h == null) return;
        int shot = Math.clamp(now.shot + by, 1, Math.max(1, r.ticks() - 1));
        // Le même point de vue : on compare mieux deux instants.
        PhotoScene.Shot from = studio.scene.camera.copy();
        game.travel(r, shot, h.name(), () -> {
            // Ce qui avait été réglé n'est pas perdu : c'est dans la corbeille, et Annuler le ramène.
            if (made(r, h)) studio.trash(KIND, r.key(h));
            mount(r, h.at(shot), from);
            landed = true;
        });
    }

    private static PhotoScene.Take take(Reel r, Highlight h, int shot) {
        PhotoScene.Take t = new PhotoScene.Take();
        t.reel = r.id();
        t.name = h.name();
        t.tick = h.tick();
        t.shot = shot;
        return t;
    }

    /** @param from la direction à garder, ou {@code null} pour la chercher */
    private void mount(Reel r, Highlight h, PhotoScene.Shot from) {
        List<Scout.Seen> seen = game.seen();
        List<Figure> actors = Scout.actors(h, seen);
        PhotoScene made = new PhotoScene();
        made.camera = game.viewer();
        made.take = take(r, h, h.shot());
        for (Figure f : actors) made.add(f);
        for (Scout.Seen s : seen) {
            if (actors.contains(s.figure())) continue;
            s.figure().hidden = true;
            made.take.extras.add(made.add(s.figure()).id);
        }
        studio.mount(made, false);
        if (made.figures.isEmpty()) {
            studio.notice = game.text("photostudio.reels.nobody");
            return;
        }
        if (from == null) aim(0);
        else {
            made.camera = from;
            settle(from);
        }
        studio.select(actors.getFirst().id);
        studio.commit();
        keep();
    }

    // Le point de vue

    /** Ceux qu'on photographie. Un passant montré peut être à trente blocs : il se verra s'il est dans le champ. */
    private List<Figure> actors() {
        return studio.scene.figures.stream().filter(f -> !f.hidden && f.isBody() && !take().extras.contains(f.id)).toList();
    }

    /** L'angle suivant parmi ceux qui montrent bien les visages. */
    public void turn() {
        if (take() == null || game.shooting() != null) return;
        game.between(() -> {
            if (take() != null) aim(take().angle + 1);
        });
    }

    private void aim(int which) {
        List<Figure> who = actors();
        if (who.isEmpty()) return;
        List<Scout.Body> bodies = new ArrayList<>();
        for (Figure f : who) {
            Fit.Eye one = game.sight(List.of(f));
            // Une tête tournée un instant ne fait pas photographier quelqu'un de dos.
            bodies.add(new Scout.Body(one.middle(), one.size(), f.yaw + f.headYaw / 2, f == who.getFirst() ? STAR : 1));
        }
        List<PhotoScene.Shot> all = Scout.angles(bodies, studio.settings.aspect(), game.sight(who));
        for (int i = 0; i < all.size(); i++) {
            int at = (which + i) % all.size();
            PhotoScene.Shot s = all.get(at);
            s.fov = new PhotoScene.Shot().fov;
            if (!settle(s)) continue;
            look(s, at);
            return;
        }
        // Rien de mesurable : chaque angle est déjà à une distance qui convient à leur taille.
        look(all.get(which % all.size()), which % all.size());
    }

    private void look(PhotoScene.Shot from, int angle) {
        studio.scene.camera = from;
        take().angle = angle;
    }

    private boolean settle(PhotoScene.Shot s) {
        return Fit.settle(s, studio.settings.aspect(), Fit.PLACE[studio.settings.fitPlace], studio.settings.fitMargin, game.sight(actors()));
    }

    // Les passants

    /** Vrai si l'un des passants se voit. */
    public boolean crowded() {
        return take() != null && take().extras.stream().map(studio.scene::find).anyMatch(f -> f != null && !f.hidden);
    }

    public int extras() {
        return take() == null ? 0 : (int) take().extras.stream().filter(id -> studio.scene.find(id) != null).count();
    }

    public void extras(boolean shown) {
        for (int id : take().extras) if (studio.scene.find(id) != null) studio.scene.find(id).hidden = !shown;
    }

    // Garder

    /** Garde la scène avec son temps fort, et une image de ce qu'on voit. */
    void keep() {
        PhotoScene.Take t = take();
        if (t == null || studio.scene.figures.isEmpty()) return;
        studio.write(studio.file(KIND, t.key()), studio.scene.toJson());
        game.snapshot(studio.small(KIND, t.key()));
    }
}
