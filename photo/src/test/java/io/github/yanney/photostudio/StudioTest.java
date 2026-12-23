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
}
