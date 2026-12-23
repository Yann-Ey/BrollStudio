package io.github.yanney.photostudio;

import io.github.yanney.photostudio.math.Vec;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Fit;
import io.github.yanney.photostudio.model.Highlight;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.Reel;
import io.github.yanney.photostudio.model.Scout;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Des temps forts d'une partie filmée à leur scène, et retour. */
class ReelsTest {
    private static final String ID = "11111111-2222-3333-4444-555555555555";

    @TempDir
    Path folder;

    private Studio studio;
    private Reel reel;
    private Highlight shiny, death;
    /** Les instants où l'on est allé, et où l'on est. */
    private final List<Integer> trips = new ArrayList<>();
    private String playing = "";
    private boolean deserted;
    /** Un autre mod empêche de dessiner les personnages hors du monde. */
    private boolean blind;
    /** Ceux d'après qui on a cadré. */
    private final Set<String> framed = new HashSet<>();

    private final Game game = (Game) Proxy.newProxyInstance(Game.class.getClassLoader(), new Class<?>[] {Game.class}, (proxy, method, args) -> switch (method.getName()) {
        case "text" -> ((Object[]) args[1]).length == 0 ? args[0] : args[0] + " " + ((Object[]) args[1])[0];
        case "profiles" -> List.of(folder.resolve("profil"), folder.resolve("autre"));
        case "replay" -> playing;
        case "travel" -> {
            // Comme dans le jeu, le studio se ferme d'abord.
            studio.saveLast();
            trips.add((int) args[1]);
            playing = ((Reel) args[0]).id();
            ((Runnable) args[3]).run();
            yield null;
        }
        case "between" -> {
            ((Runnable) args[0]).run();
            yield null;
        }
        case "viewer" -> new PhotoScene.Shot();
        case "seen" -> deserted ? List.of() : List.of(seen("player:Yann", "Yann", Scout.Part.SELF, 0), seen("mob:cow", "Vache", Scout.Part.OTHER, 2), seen("pokemon:pikachu shiny", "Pikachu", Scout.Part.OTHER, 5));
        case "sight" -> {
            @SuppressWarnings("unchecked") List<Figure> who = (List<Figure>) args[0];
            who.forEach(f -> framed.add(f.role));
            yield new Fit.Eye() {
                @Override
                public float[] see(PhotoScene.Shot from) {
                    return blind ? null : new float[] {.3f, .3f, .7f, .7f};
                }

                @Override
                public double free(Vec from, Vec to) {
                    return 1;
                }

                @Override
                public Vec middle() {
                    return new Vec(who.getFirst().x, 65, who.getFirst().z);
                }

                @Override
                public double size() {
                    return 1;
                }
            };
        }
        default -> {
            Class<?> r = method.getReturnType();
            yield r == boolean.class ? false : r == int.class ? 0 : r == float.class ? 0f : r == List.class ? List.of() : r == String.class ? "" : null;
        }
    });

    private static Scout.Seen seen(String role, String name, Scout.Part part, double z) {
        Figure f = new Figure();
        f.role = role;
        f.y = 64;
        f.z = z;
        return new Scout.Seen(f, name, part);
    }

    @BeforeEach
    void film() throws IOException, InterruptedException {
        String meta = "{\"uuid\":\"" + ID + "\",\"total_ticks\":1000}";
        Film.replay(folder.resolve("profil"), "2026-12-23T10_00_00.zip", meta);
        Film.journal(folder.resolve("profil"), ID, Film.mark("SHINY", "Shiny Pikachu", 300, -1, -1), Film.mark("DEATH", "Mort", 600, -1, -1));
        // La même partie, recopiée ailleurs, et une autre où il ne s'est rien passé.
        Film.replay(folder.resolve("autre"), "copie.zip", meta);
        Film.journal(folder.resolve("autre"), ID, Film.mark("SHINY", "Shiny Pikachu", 300, -1, -1));
        Film.replay(folder.resolve("autre"), "vide.zip", "{\"uuid\":\"99999999-2222-3333-4444-555555555555\",\"total_ticks\":1000}");
        studio = new Studio(game, folder.resolve("studio"));
        studio.opened();
        for (int i = 0; i < 200 && studio.reels.all() == null; i++) Thread.sleep(10);
        assertEquals(1, studio.reels.all().size());
        reel = studio.reels.all().getFirst();
        assertEquals("", reel.profile());
        shiny = reel.highlights().get(0);
        death = reel.highlights().get(1);
    }

    private List<String> shown() {
        return studio.scene.figures.stream().filter(f -> !f.hidden).map(f -> f.role).toList();
    }

    @Test
    void theCameraStepsBackEvenWhenNothingCanBeMeasured() {
        blind = true;
        studio.reels.visit(reel, shiny);
        PhotoScene.Shot from = studio.scene.camera;
        Figure star = studio.figure();
        // Sans cela, elle resterait dans la tête de celui qui filmait.
        assertTrue(from.position().sub(new Vec(star.x, 65, star.z)).length() > 1.5);
        int angle = studio.scene.take.angle;
        studio.reels.turn();
        assertNotEquals(angle, studio.scene.take.angle);
        assertTrue(studio.reels.made(reel, shiny));
    }

    @Test
    void aPasserByNeverChangesTheFraming() {
        studio.reels.visit(reel, shiny);
        studio.reels.extras(true);
        assertTrue(shown().contains("mob:cow"));
        framed.clear();
        studio.reels.turn();
        assertEquals(Set.of("pokemon:pikachu shiny", "player:Yann"), framed);
    }

    @Test
    void aHighlightIsAReadyScene() {
        assertFalse(studio.reels.made(reel, shiny));
        studio.reels.visit(reel, shiny);
        assertEquals(List.of(shiny.shot()), trips);
        assertEquals(List.of("pokemon:pikachu shiny", "player:Yann"), shown());
        assertEquals("pokemon:pikachu shiny", studio.figure().role);
        assertTrue(studio.reels.landed);
        assertTrue(studio.reels.reachable());
        // La vache est là aussi, mais on ne la voit que si on le demande.
        assertEquals(1, studio.reels.extras());
        assertFalse(studio.reels.crowded());
        studio.reels.extras(true);
        assertTrue(studio.reels.crowded());
        assertEquals(3, shown().size());
        assertTrue(studio.reels.made(reel, shiny));
        // On y est déjà : rien ne bouge.
        studio.reels.visit(reel, shiny);
        assertEquals(1, trips.size());
    }

    @Test
    void whatWasChangedIsFoundAgain() {
        studio.reels.visit(reel, shiny);
        studio.figure().scale = 2;
        studio.commit();
        studio.reels.visit(reel, death);
        assertEquals("Mort", studio.scene.take.name);
        studio.reels.visit(reel, shiny);
        assertEquals(2, studio.scene.figures.getFirst().scale);
        // Le studio fermé puis rouvert ailleurs, tout est encore là.
        studio.saveLast();
        Studio later = new Studio(game, folder.resolve("studio"));
        playing = "";
        later.reels.visit(reel, shiny);
        assertEquals(2, later.scene.figures.getFirst().scale);
        assertEquals("Shiny Pikachu", later.scene.take.name);
    }

    @Test
    void anotherInstantStartsAgain() {
        studio.reels.visit(reel, shiny);
        studio.figure().scale = 2;
        studio.commit();
        studio.scene.camera.yaw = 77;
        studio.reels.again(Reels.SECOND);
        assertEquals(List.of(shiny.shot(), shiny.shot() + 20), trips);
        assertEquals(1, studio.scene.figures.getFirst().scale);
        // Le même côté, pour comparer.
        assertEquals(77, studio.scene.camera.yaw);
        // Revenir plus tard ramène à cet instant-là, pas au premier.
        studio.reels.visit(reel, death);
        studio.reels.visit(reel, shiny);
        assertEquals(shiny.shot() + 20, trips.getLast());
        // Jamais avant le début.
        for (int i = 0; i < 40; i++) studio.reels.again(-Reels.SECOND);
        assertEquals(1, trips.getLast());
    }

    @Test
    void theOldSceneIsPutAside() {
        studio.scene.add(new Figure()).role = "pokemon:eevee";
        studio.commit();
        studio.reels.visit(reel, shiny);
        assertFalse(shown().contains("pokemon:eevee"));
        assertEquals(1, studio.list("scenes").size());
        assertTrue(studio.notice.contains(studio.list("scenes").getFirst()));
        // Une scène de temps fort est déjà gardée : rien de plus à mettre de côté.
        studio.reels.visit(reel, death);
        assertEquals(1, studio.list("scenes").size());
    }

    @Test
    void anEmptyPlaceSaysSo() {
        deserted = true;
        studio.reels.visit(reel, shiny);
        assertEquals("photostudio.reels.nobody", studio.notice);
        assertNotNull(studio.scene.take);
        // Rien à garder : la prochaine fois, il cherchera encore.
        studio.saveLast();
        assertFalse(studio.reels.made(reel, shiny));
    }

    @Test
    void anEmptiedSceneIsNoLongerAHighlight() {
        studio.reels.visit(reel, shiny);
        studio.empty();
        assertNull(studio.scene.take);
        assertTrue(studio.reels.made(reel, shiny));
        assertFalse(studio.reels.reachable());
        studio.reels.turn();
        studio.reels.again(20);
        assertEquals(1, trips.size());
    }

    /** Le jeu s'arrête d'un coup : ce que le studio avait mis à l'abri est encore sur le disque. */
    private Studio crashed(PhotoScene scene) throws IOException {
        Path scenes = Files.createDirectories(folder.resolve("studio/scenes"));
        Files.writeString(scenes.resolve("secours.json"), scene.toJson());
        playing = "";
        return new Studio(game, folder.resolve("studio"));
    }

    @Test
    void aCrashGivesTheHighlightBackToItsReel() throws IOException {
        studio.reels.visit(reel, shiny);
        studio.saveLast();
        studio.figure().scale = 3;
        Studio later = crashed(studio.scene);
        later.wake();
        assertEquals("", later.found);
        assertEquals(List.of(), later.list("scenes"));
        later.reels.visit(reel, shiny);
        assertEquals(3, later.scene.figures.getFirst().scale);
    }

    @Test
    void aLostSceneWaitsWhileOneLooksAtAHighlight() throws IOException {
        PhotoScene mine = new PhotoScene();
        mine.add(new Figure()).role = "pokemon:eevee";
        Studio later = crashed(mine);
        later.wake();
        assertTrue(later.lost());
        later.reels.visit(reel, shiny);
        assertFalse(later.lost());
        // De retour à une scène à lui, le studio la lui propose encore.
        later.empty();
        assertTrue(later.lost());
        later.answerFound(true);
        assertEquals("pokemon:eevee", later.scene.figures.getFirst().role);
        assertFalse(later.lost());
    }

    @Test
    void anotherAngleKeepsTheCast() {
        studio.reels.visit(reel, shiny);
        float yaw = studio.scene.camera.yaw;
        studio.reels.turn();
        assertEquals(1, studio.scene.take.angle);
        assertTrue(Math.abs(yaw - studio.scene.camera.yaw) >= 45);
        assertEquals(2, shown().size());
        // Comme tout mouvement de caméra, ce n'est pas un geste à annuler.
        studio.figure().scale = 2;
        studio.commit();
        yaw = studio.scene.camera.yaw;
        studio.undo(true);
        assertEquals(1, studio.figure().scale);
        assertEquals(yaw, studio.scene.camera.yaw);
        assertEquals(1, studio.scene.take.angle);
    }

    @Test
    void menusReplayedByOtherModsStayAway() {
        assertTrue(Reels.intrudes("com.cobblemon.mod.common.client.gui.startselection.StarterSelectionScreen"));
        // Dans le jeu installé, les classes de Minecraft gardent leur paquet mais pas leur nom.
        assertFalse(Reels.intrudes("net.minecraft.class_434"));
        assertFalse(Reels.intrudes("com.moulberry.flashback.screen.SaveReplayScreen"));
    }
}
