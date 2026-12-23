package io.github.yanney.photostudio;

import io.github.yanney.photostudio.model.Album;
import io.github.yanney.photostudio.model.Compare;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.PhotoSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ce que le studio écrit, et ce qu'il retrouve après un arrêt du jeu. */
class StudioTest {
    @TempDir
    Path folder;

    private String shader = "";

    /** Un jeu qui ne fait rien : chaque question reçoit la réponse la plus vide. */
    private final Game game = (Game) Proxy.newProxyInstance(Game.class.getClassLoader(), new Class<?>[] {Game.class}, (proxy, method, args) -> {
        if (method.getName().equals("text")) return ((Object[]) args[1]).length == 0 ? (String) args[0] : args[0] + " " + ((Object[]) args[1])[0];
        if (method.getName().equals("shader") && args == null) return shader;
        if (method.getName().equals("shaders")) return List.of("a.zip", "b.zip", "c.zip");
        if (method.getName().equals("attack")) return new Game.Attack(1, false, false, false, ((Figure) args[0]).subject().startsWith(Figure.EFFECT));
        Class<?> r = method.getReturnType();
        return r == boolean.class ? false : r == int.class ? 0 : r == float.class ? 0f : r == List.class ? List.of() : r == String.class ? "" : null;
    });

    private Studio open() {
        Studio s = new Studio(game, folder);
        s.recover();
        if (s.last() != null) s.scene = s.last();
        s.opened();
        return s;
    }

    private static void add(Studio s, String role) {
        s.scene.add(new Figure()).role = role;
    }

    @Test
    void aSceneSurvivesTheGameStopping() {
        Studio s = open();
        add(s, "pokemon:pikachu");
        s.saveLast();
        s = open();
        assertEquals("", s.found);
        add(s, "pokemon:charizard");
        // La photo met la scène à l'abri avant de commencer. Puis le jeu s'arrête : personne ne ferme le studio.
        s.shoot();
        Studio after = open();
        assertFalse(after.found.isEmpty());
        // Elle n'est pas remontée d'elle-même : si c'est elle qui a arrêté le jeu, il recommencerait.
        assertEquals(1, after.scene.figures.size());
        assertEquals(List.of(after.found), after.list("scenes"));
        after.answerFound(true);
        assertEquals("", after.found);
        assertEquals(List.of("pokemon:pikachu", "pokemon:charizard"), after.scene.figures.stream().map(f -> f.role).toList());
        // Fermé normalement, il n'y a plus rien à retrouver.
        after.saveLast();
        assertEquals("", open().found);
    }

    @Test
    void anUntouchedSceneIsNotFoundAgain() throws IOException {
        Studio s = open();
        s.shoot();
        assertFalse(Files.exists(folder.resolve("scenes/secours.json")));
        add(s, "pokemon:pikachu");
        s.saveLast();
        // La même que la dernière fermée : elle est déjà là, il n'y a rien à demander.
        Files.copy(folder.resolve("scenes/dernier.json"), folder.resolve("scenes/secours.json"));
        assertEquals("", open().found);
        assertFalse(Files.exists(folder.resolve("scenes/secours.json")));
        // Un fichier coupé en deux n'empêche pas d'ouvrir le studio.
        Files.writeString(folder.resolve("scenes/secours.json"), "{\"figures\": [");
        assertEquals("", open().found);
    }

    @Test
    void aPhotoLooksLikeTheScreen() {
        Studio s = open();
        assertEquals(List.of(PhotoSettings.PLAIN), s.looks());
        shader = "b.zip";
        assertEquals(List.of("b.zip"), s.looks());
        // Celui de l'écran en dernier, et une seule fois ; un shader supprimé ne compte plus.
        s.settings.looks.addAll(List.of("b.zip", "c.zip", "parti.zip", PhotoSettings.PLAIN));
        assertEquals(List.of("c.zip", PhotoSettings.PLAIN, "b.zip"), s.looks());
        s.settings.looks.remove(PhotoSettings.SCREEN);
        s.settings.looks.remove("b.zip");
        assertEquals(List.of("c.zip", PhotoSettings.PLAIN), s.looks());
        s.settings.looks.clear();
        assertEquals(List.of("b.zip"), s.looks());
        shader = "dossier effacé";
        assertEquals(List.of(PhotoSettings.PLAIN), s.looks());
    }

    @Test
    void aPhotoTakesTheNameOfItsScene() throws IOException {
        Studio s = open();
        add(s, "pokemon:charmander");
        s.commit();
        s.saveScene("one block/Salamèche");
        assertEquals("Salamèche", s.scene.name);
        // Enregistrer n'est pas un geste : annuler enlève le personnage, pas le nom.
        s.undo(true);
        assertTrue(s.scene.figures.isEmpty());
        assertEquals("Salamèche", s.scene.name);
        s.undo(false);
        s.shoot();
        try (var all = Files.list(s.photos())) {
            Path photo = all.findFirst().orElseThrow();
            assertTrue(photo.getFileName().toString().endsWith("_salameche"), photo.toString());
            Files.writeString(photo.resolve("sans-shader_1-tout.png"), "");
        }
        // Remonter la scène d'une photo lui rend aussi son nom.
        Album.Photo photo = Album.read(s.photos()).getFirst();
        s.empty();
        assertEquals("", s.scene.name);
        s.loadPhoto(photo, false);
        assertEquals("Salamèche", s.scene.name);
        assertEquals(1, s.scene.figures.size());
    }

    @Test
    void theVersionsAreTakenSmallToBeCompared() {
        Studio s = open();
        add(s, "pokemon:pikachu");
        s.compareVersions();
        // Une seule version : il n'y a rien à comparer.
        assertTrue(s.compare.cards.isEmpty());
        s.addVersion();
        s.addVersion();
        s.compareVersions();
        assertEquals(List.of(0, 1, 2), s.compare.cards.stream().map(Compare.Card::version).toList());
        // Elles ne vont pas dans l'album.
        assertFalse(Files.exists(s.photos()));
        s.compared(true);
        assertTrue(s.compared);
        s.compareVersions();
        s.compared(false);
        assertTrue(s.compare.cards.isEmpty());
    }

    @Test
    void aNewAttackGoesFromTheChosenOneToTheOther() {
        Studio s = open();
        add(s, "pokemon:charizard");
        add(s, "pokemon:pikachu");
        add(s, "pokemon:eevee");
        Figure dragon = s.scene.figures.get(0), mouse = s.scene.figures.get(1), fox = s.scene.figures.get(2);
        mouse.z = 6;
        // Derrière lui : il ne l'attaque pas de lui-même.
        fox.z = -3;
        s.select(dragon.id);
        Figure fire = s.add("attack:flamethrower");
        assertEquals(dragon.id, fire.from);
        assertEquals(mouse.id, fire.to);
        // Une de plus alors que l'attaque est choisie : pour les mêmes.
        Figure more = s.add("attack:thunderbolt");
        assertEquals(dragon.id, more.from);
        assertEquals(mouse.id, more.to);
        s.select(fox.id);
        s.toggle(mouse.id);
        assertEquals(mouse.id, s.add("attack:tackle").to);
        s.select(mouse.id);
        Figure hit = s.add("attack:impact_fire");
        assertEquals(mouse.id, hit.to);
        assertEquals(0, hit.from);
        assertEquals(6, hit.z);
        // Changée de lanceur, elle rejoint le nouveau.
        s.link(fire, fox.id, dragon.id);
        assertEquals(-3, fire.z);
        assertFalse(s.away(fire));
        fire.y += 1;
        assertTrue(s.away(fire));
        s.home(fire);
        assertFalse(s.away(fire));
        // Le lanceur bouge et l'attaque suit : un seul geste à annuler.
        s.commit();
        fox.x = 20;
        s.commit();
        assertEquals(20, fire.x);
        s.undo(true);
        assertEquals(0, s.scene.find(fire.id).x);
        s.select(fox.id);
        s.delete();
        assertEquals(0, s.scene.find(fire.id).from);
    }

    @Test
    void anEffectStaysAroundOneFigure() {
        Studio s = open();
        add(s, "pokemon:charizard");
        add(s, "pokemon:pikachu");
        add(s, "ball:great_ball");
        Figure dragon = s.scene.figures.get(0), mouse = s.scene.figures.get(1), ball = s.scene.figures.get(2);
        mouse.z = 6;
        mouse.yaw = 180;
        ball.z = 30;
        // Le dragon est juste en face, mais un soin ne vise personne.
        s.select(mouse.id);
        Figure heal = s.add("attack:effect_heal");
        assertEquals(mouse.id, heal.from);
        assertEquals(0, heal.to);
        assertEquals(6, heal.z);
        // Autour d'une Ball, la sortie de Ball prend ses couleurs.
        s.select(ball.id);
        assertEquals("attack:effect_send[ball=great_ball]", s.add("attack:effect_send").role);
        // Devenu une attaque, il part de celui qu'il entourait vers celui d'en face.
        s.become(heal, "attack:flamethrower");
        assertEquals(mouse.id, heal.from);
        assertEquals(dragon.id, heal.to);
        assertEquals(6, heal.z);
        // Un impact se voit sur celui qui le reçoit : il le rejoint.
        s.become(heal, "attack:impact_fire");
        assertEquals(dragon.id, heal.to);
        assertEquals(0, heal.z);
        // De nouveau un effet, il reste là où on le voyait.
        s.become(heal, "attack:effect_shiny");
        assertEquals(dragon.id, heal.from);
        assertEquals(0, heal.to);
        assertEquals(0, heal.z);
        assertFalse(s.away(heal));
    }
}
