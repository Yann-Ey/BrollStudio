package io.github.yanney.brollstudio.link;

import io.github.yanney.brollstudio.Studio;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Exporte les plans des parties qui viennent d'être jouées, une partie après l'autre. Seulement au menu, et quand personne n'a
 * touché la souris depuis un moment : relancer une partie juste après un échec ne doit jamais attendre un export.
 */
final class AutoExport {
    /** Sans personne avant de commencer, puis entre deux parties. */
    static final long ALONE = 180_000, BETWEEN = 5_000;
    /** Au-delà, ce replay ne s'ouvrira pas. */
    private static final long OPENING = 120_000;
    /** Le décor se charge avant la première image. */
    private static final long SETTLING = 4_000;
    /** Une minute en 4K pèse environ 600 Mo : on ne remplit jamais le disque. */
    private static final long ROOM = 20_000_000_000L;

    private final Studio studio;
    private final Tools tools;
    /** Les replays déjà regardés, faits ou sans plan. */
    private final Set<Path> seen = new HashSet<>();
    private String still;
    private long since, wait = ALONE;
    /** Le replay en cours, ou {@code null}. */
    private Path running;
    private boolean exporting;
    /** Il reste des replays à regarder. */
    private boolean more;
    /** Le joueur a arrêté un export : on ne recommence pas avant le prochain lancement du jeu. */
    private boolean off;

    AutoExport(Studio studio, Tools tools) {
        this.studio = studio;
        this.tools = tools;
    }

    /** À chaque tick, dans une partie, un replay ou les menus. */
    void tick(long now) {
        if (off) return;
        try {
            if (running != null) {
                follow(now);
                return;
            }
            String posture = studio.settings.autoExport ? studio.game.stillness() : null;
            if (posture == null || !posture.equals(still)) {
                still = posture;
                since = now;
                return;
            }
            if (now - since < wait || tools.busy() || !Replays.installed()) return;
            running = next();
            // Un seul replay relu par tick : au menu, le jeu ne se fige pas même avec des dizaines de parties.
            if (running == null && more) return;
            since = now;
            wait = ALONE;
            exporting = false;
            if (running != null) Replays.open(running);
        } catch (ReflectiveOperationException | IOException | RuntimeException e) {
            off = true;
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Export automatique impossible", e);
        }
    }

    /** La plus ancienne partie d'abord : les vidéos sortent dans l'ordre du tournage. */
    private Path next() throws ReflectiveOperationException, IOException {
        if (Files.getFileStore(studio.game.folder()).getUsableSpace() < ROOM) {
            off = true;
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Export automatique arrêté : moins de 20 Go libres sur le disque");
            return null;
        }
        List<Path> all = Replays.all();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (!seen.add(all.get(i))) continue;
            more = i > 0;
            UUID id = Replays.id(all.get(i));
            return id != null && studio.moments.unexported(id) ? all.get(i) : null;
        }
        more = false;
        return null;
    }

    private void follow(long now) throws ReflectiveOperationException {
        if (!studio.moments.replaying()) {
            // Fermé par le joueur, ou jamais ouvert.
            if (exporting || now - since > OPENING) off = true;
            return;
        }
        if (!exporting) {
            if (studio.moments.journal() == null) {
                since = now;
                return;
            }
            if (now - since < SETTLING) return;
            exporting = true;
            String name = running.getFileName().toString();
            if (tools.exportAll(name.substring(0, name.length() - ".zip".length())) > 0) return;
        }
        if (tools.busy()) return;
        if (tools.stopped()) {
            off = true;
            return;
        }
        studio.moments.journal().exported();
        running = null;
        wait = BETWEEN;
        studio.game.leave();
    }
}
