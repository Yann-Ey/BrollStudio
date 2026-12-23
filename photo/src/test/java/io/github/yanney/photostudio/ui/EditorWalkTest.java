package io.github.yanney.photostudio.ui;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import io.github.yanney.photostudio.Film;
import io.github.yanney.photostudio.Game;
import io.github.yanney.photostudio.Studio;
import io.github.yanney.photostudio.math.Vec;
import io.github.yanney.photostudio.model.Effects;
import io.github.yanney.photostudio.model.Face;
import io.github.yanney.photostudio.model.FacePaint;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Fit;
import io.github.yanney.photostudio.model.Highlight;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Reel;
import io.github.yanney.photostudio.model.Scout;
import io.github.yanney.photostudio.model.Shoot;
import io.github.yanney.photostudio.model.Shortcut;
import io.github.yanney.photostudio.model.Stance;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

/** Quelqu'un qui clique partout, très vite et sans réfléchir : rien de ce qu'il fait ne doit arrêter le jeu. */
class EditorWalkTest {
    private static final int STEPS = 4000;
    private static final String GAME = "11111111-2222-3333-4444-555555555555";

    @TempDir
    Path folder;

    /** Un écran sans image. Il vérifie seulement qu'on lui rend ce qu'on lui emprunte. */
    static final class Blank implements Board {
        int width = 640, height = 360, clips, raised;

        @Override
        public int width() {
            return width;
        }

        @Override
        public int height() {
            return height;
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {}

        @Override
        public void sheet(int x, int y, int u, int v, int w, int h) {}

        @Override
        public void text(String s, int x, int y, int argb) {
            if (s == null) throw new IllegalArgumentException("texte absent");
        }

        @Override
        public int textWidth(String s) {
            return s.length() * 6;
        }

        @Override
        public void clip(int x0, int y0, int x1, int y1) {
            clips++;
        }

        @Override
        public void unclip() {
            clips--;
        }

        @Override
        public void over() {
            if (clips <= 0) throw new IllegalStateException("tout l'écran serait touché");
        }

        @Override
        public void raise() {
            raised++;
        }

        @Override
        public void lower() {
            raised--;
        }
    }

    private final Set<String> untranslated = new TreeSet<>();

    private Game game(Random r, Studio[] studio) throws IOException {
        Map<String, String> words = new Gson().fromJson(Files.readString(Path.of("src/client/resources/assets/photostudio/lang/fr_fr.json")), new TypeToken<Map<String, String>>() {}.getType());
        return (Game) Proxy.newProxyInstance(Game.class.getClassLoader(), new Class<?>[] {Game.class}, (proxy, method, args) -> switch (method.getName()) {
            case "text" -> {
                String known = words.get((String) args[0]);
                if (known == null) untranslated.add((String) args[0]);
                yield known == null ? args[0] : String.format(known, (Object[]) args[1]);
            }
            case "textOrNull" -> words.get((String) args[0]);
            case "parts" -> List.of(new Game.Part("root/body", "corps", false), new Game.Part("root/body/head", "tête", false), new Game.Part("root/body/arm", "bras", true),
                    new Game.Part("root/tail", "queue", false), new Game.Part("root/tail/tail2", "queue 2", false), new Game.Part("root/tail/tail2/tail3", "queue 3", false));
            // Une attitude que le studio ne connaît pas encore : elle garde son nom.
            case "stances" -> List.of("", "SLEEP", "NOUVELLE", Stance.named("battle-standing"));
            case "actions" -> List.of("cry", "physical");
            // Un effet entre dans la scène comme une attaque.
            case "catalog" -> args[0].equals(Effects.KIND) ? Effects.names().stream().map(Figure.ATTACK::concat).toList() : IntStream.range(0, 90).mapToObj(i -> args[0] + "chose_" + i).toList();
            case "files" -> List.of("un.png", "deux.png", "dossier/trois.png");
            case "traits" -> List.of(new Game.Trait("facing", "north", List.of("north", "south")), new Game.Trait("lit", "true", List.of("true", "false")));
            case "gearTraits" -> List.of(new Game.Trait("dye", "", List.of("", "ff0000", "00ff00")));
            case "suggestRole", "suggestItem" -> List.of("pikachu", "diamond_sword");
            case "shaders" -> List.of("Complementary.zip", "BSL.zip");
            case "shader" -> r.nextBoolean() ? "" : "BSL.zip";
            case "rules" -> List.of(new Game.Rule("doDaylightCycle", true), new Game.Rule("doMobSpawning", false));
            case "around" -> {
                Figure f = new Figure();
                f.role = "pokemon:pikachu";
                yield new ArrayList<>(List.of(f, new Figure()));
            }
            case "aimed" -> r.nextBoolean() ? new int[] {r.nextInt(9), 64, r.nextInt(9)} : null;
            // Une attaque d'un mod qui n'est plus là reste dans la scène, sans rien montrer.
            case "attack" -> r.nextInt(4) == 0 ? null : new Game.Attack(3.5f, r.nextBoolean(), r.nextBoolean(), r.nextBoolean(), ((Figure) args[0]).subject().startsWith(Figure.EFFECT));
            case "strongest" -> 1.25f;
            case "features" -> r.nextInt(4) == 0 ? null : FacePaint.traits(r.ints(64).toArray(), Face.OWN);
            case "between" -> {
                ((Runnable) args[0]).run();
                yield null;
            }
            case "sight" -> new Fit.Eye() {
                @Override
                public float[] see(PhotoScene.Shot from) {
                    return r.nextInt(8) == 0 ? null : new float[] {.2f, .1f, .8f, .9f};
                }

                @Override
                public double free(Vec from, Vec to) {
                    return r.nextDouble();
                }

                @Override
                public Vec middle() {
                    return new Vec(0, 64, 0);
                }

                @Override
                public double size() {
                    return 1;
                }
            };
            case "profiles" -> List.of(folder.resolve("profil"));
            // Tantôt les mêmes mods qu'au tournage, tantôt pas la même version, tantôt un mod en moins.
            case "installed" -> new Reel.Installed(Map.of("cobblemon", r.nextBoolean() ? "1.8.4" : "1.7.3"), Map.of("minecraft:item", r.nextInt(4) == 0 ? Set.of() : Set.of("cobblemon")));
            case "replay" -> r.nextBoolean() ? "" : GAME;
            case "viewer" -> new PhotoScene.Shot();
            case "seen" -> {
                Figure self = new Figure(), wild = new Figure();
                self.role = "player:Yann";
                wild.role = "pokemon:pikachu shiny";
                yield r.nextInt(5) == 0 ? List.of() : List.of(new Scout.Seen(self, "Yann", Scout.Part.SELF), new Scout.Seen(wild, "Pikachu", Scout.Part.OTHER), new Scout.Seen(new Figure(), "", Scout.Part.OTHER));
            }
            // Le studio se ferme, puis s'ouvre dans le replay. Parfois, le joueur a renoncé en chemin.
            case "travel" -> {
                studio[0].saveLast();
                if (r.nextInt(6) > 0) ((Runnable) args[3]).run();
                yield null;
            }
            // Tantôt des images, tantôt seulement un fichier Photoshop, tantôt rien.
            case "shoot" -> {
                @SuppressWarnings("unchecked") List<Shoot> list = (List<Shoot>) args[0];
                Path to = Files.createDirectories((Path) args[1]);
                int way = r.nextInt(3);
                for (Shoot s : list.subList(0, Math.min(3, list.size()))) if (way < 2) Files.writeString(to.resolve(s.file() + (way == 0 ? ".png" : "_calques.psd")), "");
                // Des photos d'essai : elles sont prises, ou le joueur les a arrêtées.
                if (((PhotoSettings) args[2]).isDraft()) studio[0].compared(way == 0);
                yield null;
            }
            case "shooting" -> r.nextInt(50) == 0 ? new int[] {1, 2} : null;
            case "picture", "card" -> Game.Shown.values()[r.nextInt(3)];
            case "fetchSkin" -> {
                @SuppressWarnings("unchecked") Consumer<String> done = (Consumer<String>) args[1];
                if (r.nextBoolean()) done.accept("recu.png");
                yield null;
            }
            default -> {
                Class<?> type = method.getReturnType();
                yield type == boolean.class ? r.nextInt(4) > 0 : type == int.class ? 0 : type == float.class ? 0f : type == List.class ? List.of() : type == String.class ? args == null ? "monde" : String.valueOf(args[0]) : null;
            }
        });
    }

    /** Un point au hasard, plus souvent là où il y a des boutons. */
    private static int[] point(Random r, Blank b) {
        int x = r.nextInt(b.width), y = r.nextInt(b.height);
        return switch (r.nextInt(10)) {
            case 0, 1, 2, 3, 4 -> new int[] {r.nextInt(Math.min(290, b.width)), y};
            case 5, 6 -> new int[] {b.width / 2 + (int) (r.nextGaussian() * 90), b.height / 2 + (int) (r.nextGaussian() * 70)};
            case 7 -> new int[] {b.width - 1 - r.nextInt(30), y};
            case 8 -> new int[] {x, b.height - 1 - r.nextInt(24)};
            default -> new int[] {x, y};
        };
    }

    /** Deux parties filmées, avec un temps fort de chaque sorte. */
    private void film() throws IOException {
        Path profile = folder.resolve("profil");
        Film.replay(profile, "2026-12-23T10_00_00.zip", "{\"uuid\":\"" + GAME + "\",\"world_name\":\"Mon île\",\"total_ticks\":9000,\"modVersions\":{\"cobblemon\":\"1.8.4\"},\"customNamespacesForRegistries\":{\"minecraft:item\":[\"cobblemon\"]}}");
        Film.journal(profile, GAME, Arrays.stream(Highlight.Kind.values()).map(k -> Film.mark(k.name(), "Shiny chose_" + k.ordinal(), 100 + 200 * k.ordinal(), -1, -1)).toArray(String[]::new));
        Film.replay(profile, "Une autre.zip", "{\"uuid\":\"99999999-2222-3333-4444-555555555555\",\"total_ticks\":50,\"markers\":{\"5\":{\"description\":\"\"}}}");
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 4, 5, 6, 7, 8})
    void nothingStopsTheStudio(long seed) throws Exception {
        film();
        Random r = new Random(seed);
        Blank board = new Blank();
        Studio[] made = new Studio[1];
        Studio studio = made[0] = new Studio(game(r, made), folder);
        studio.recover();
        studio.opened();
        // Les parties sont lues à côté : sans les attendre, une même graine ne ferait pas toujours les mêmes gestes.
        while (studio.reels.all() == null) Thread.sleep(5);
        assertEquals(2, studio.reels.all().size());
        // Les deux derniers restent au menu du jeu, où il n'y a que la liste des temps forts.
        boolean lobby = seed > 6;
        Editor editor = lobby ? Editor.lobby(studio) : new Editor(studio);
        String last = "";
        for (int i = 0; i < STEPS; i++) {
            if (lobby && editor.window() == Editor.Window.NONE) editor = Editor.lobby(studio);
            int[] at = point(r, board);
            int w = board.width, h = board.height;
            try {
                switch (r.nextInt(24)) {
                    case 0 -> editor.type(List.of("a", "7", "-", "é", ".", "%", " ", "12", "/", "\\").get(r.nextInt(10)));
                    case 1 -> editor.scroll(at[0], at[1], r.nextInt(3) - 1.5, w, h);
                    case 2 -> editor.key(true, false, false);
                    case 3 -> editor.key(false, true, false);
                    case 4 -> editor.key(false, false, true);
                    case 5 -> {
                        if (editor.listening()) editor.bind(r.nextInt(300) - 1);
                        else if (!editor.typing()) editor.run(Shortcut.values()[r.nextInt(Shortcut.values().length)]);
                    }
                    case 6 -> editor.turnPage(r.nextBoolean() ? 1 : -1);
                    case 7 -> {
                        if (r.nextInt(12) == 0) {
                            board.width = 320 + r.nextInt(640);
                            board.height = 200 + r.nextInt(340);
                        }
                    }
                    case 8 -> editor.fine(r.nextBoolean());
                    case 9 -> editor.paste(List.of("Salamèche %s", "", "1e99", "NaN", "https://exemple.fr/skin.png", "{}").get(r.nextInt(6)));
                    default -> {
                        last = "clic " + at[0] + "," + at[1];
                        editor.draw(board, editor.pane(w, h, 0, 0), at[0], at[1]);
                        boolean taken = editor.press(at[0], at[1], r.nextInt(5) == 0 ? 1 : 0, w, h);
                        if (!taken && !studio.scene.figures.isEmpty()) studio.select(studio.scene.figures.get(r.nextInt(studio.scene.figures.size())).id);
                        for (int k = r.nextInt(3); k >= 0; k--) editor.draw(board, editor.pane(w, h, 0, 0), at[0] + r.nextInt(40) - 20, at[1] + r.nextInt(10) - 5);
                        editor.release();
                    }
                }
                editor.draw(board, editor.pane(w, h, 0, 0), at[0], at[1]);
            } catch (RuntimeException e) {
                throw new AssertionError("graine " + seed + ", geste " + i + ", " + last + ", fenêtre " + editor.window(), e);
            }
            if (board.clips != 0 || board.raised != 0) fail("dessin mal refermé, graine " + seed + ", geste " + i);
            // Une foule de foules : on repart de zéro avant que l'essai ne s'éternise.
            if (studio.scene.figures.size() > 80) studio.empty();
        }
        // Ce qui reste se garde et se relit sans rien perdre.
        String kept = studio.scene.toJson();
        assertEquals(kept, PhotoScene.fromJson(kept).toJson());
        assertEquals(Set.of(), untranslated);
    }
}
