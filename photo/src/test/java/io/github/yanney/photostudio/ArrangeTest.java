package io.github.yanney.photostudio;

import io.github.yanney.photostudio.math.Vec;
import io.github.yanney.photostudio.model.Face;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Fit;
import io.github.yanney.photostudio.model.Layouts;
import io.github.yanney.photostudio.model.Lens;
import io.github.yanney.photostudio.model.Limb;
import io.github.yanney.photostudio.model.Mood;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.Poses;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Monter une composition, dans un monde plat où chaque Pokémon est une boîte. */
class ArrangeTest {
    private static final double GROUND = 64;

    @TempDir
    Path folder;

    /** Celui qu'on essaie : ce qui arrive se pose devant sa caméra. */
    private Studio studio;

    /** Le plafond d'une grotte, ou rien. */
    private double roof = 1e9;

    /** La taille naturelle d'une espèce : largeur, hauteur. */
    private static double[] natural(Figure f) {
        return f.role.contains("onix") ? new double[] {3, 6} : f.role.contains("wailord") ? new double[] {12, 4} : new double[] {1.2, 1};
    }

    private final class Boxes implements Fit.Eye {
        private final List<Vec> all = new ArrayList<>();

        private Boxes(List<Figure> who) {
            for (Figure f : who) {
                double[] size = natural(f);
                for (int i = 0; i < 8; i++) all.add(new Vec(f.x + ((i & 1) - .5) * size[0] * f.scale, f.y + (i >> 1 & 1) * size[1] * f.scale, f.z + ((i >> 2) - .5) * .1 * f.scale));
            }
        }

        @Override
        public float[] see(PhotoScene.Shot s) {
            Lens lens = new Lens();
            lens.set(new Matrix4f().rotation(s.turn().conjugate()), new Matrix4f().perspective((float) Math.toRadians(s.fov), 16 / 9f, .05f, 5000));
            float[] r = {9, 9, -9, -9};
            for (Vec v : all) {
                Vec d = v.sub(s.position());
                Vector3f p = lens.screen(new Vector3f((float) d.x(), (float) d.y(), (float) d.z()));
                if (p == null) return null;
                float x = p.x, y = p.y;
                r = new float[] {Math.min(r[0], x), Math.min(r[1], y), Math.max(r[2], x), Math.max(r[3], y)};
            }
            return r;
        }

        @Override
        public double free(Vec from, Vec to) {
            return Math.max(from.y(), to.y()) > roof ? .5 : 1;
        }

        @Override
        public Vec middle() {
            Vec sum = Vec.ZERO;
            for (Vec v : all) sum = sum.add(v.scale(1. / all.size()));
            return sum;
        }

        @Override
        public double size() {
            return all.stream().mapToDouble(v -> v.sub(middle()).length()).max().orElseThrow();
        }
    }

    private final Game game = (Game) Proxy.newProxyInstance(Game.class.getClassLoader(), new Class<?>[] {Game.class}, (proxy, method, args) -> switch (method.getName()) {
        case "text" -> args[0];
        case "between" -> {
            ((Runnable) args[0]).run();
            yield null;
        }
        case "sight" -> {
            @SuppressWarnings("unchecked") List<Figure> who = (List<Figure>) args[0];
            yield new Boxes(who);
        }
        case "bringInFront" -> {
            Figure f = (Figure) args[0];
            f.x = 10 + studio.scene.camera.x;
            f.y = GROUND;
            f.z = 20 + studio.scene.camera.z;
            yield null;
        }
        case "toGround" -> {
            ((Figure) args[0]).y = GROUND;
            yield null;
        }
        case "stances" -> List.of("", "WALK", "pose:battle-standing");
        default -> {
            Class<?> r = method.getReturnType();
            yield r == boolean.class ? false : r == int.class ? 0 : r == float.class ? 0f : r == List.class ? List.of() : r == String.class ? "" : null;
        }
    });

    private Studio studio() {
        studio = new Studio(game, folder);
        studio.scene.camera.yaw = 0;
        studio.commit();
        return studio;
    }

    private static double tall(Figure f) {
        return natural(f)[1] * f.scale;
    }

    @Test
    void aDuelStandsInFrontOfTheCamera() {
        Studio s = studio();
        PhotoScene.Shot before = s.scene.camera.copy();
        s.arrange("layout:duel");
        Layouts.Layout l = Layouts.of("duel");
        assertEquals(2, s.scene.figures.size());
        Figure left = s.scene.figures.getFirst(), right = s.scene.figures.getLast();
        // La caméra regarde vers le sud : la gauche de l'image est à l'est.
        assertTrue(left.x > right.x);
        assertEquals(20, left.z, 1e-6);
        assertEquals(20 - l.focus(), s.scene.camera.z, 1e-6);
        assertEquals(GROUND + l.high(), s.scene.camera.y, 1e-6);
        assertEquals(l.fov(), s.scene.camera.fov);
        // Chacun remplit sa place, en hauteur ou en largeur.
        Layouts.Place first = l.places().getFirst();
        assertEquals(Math.min(first.tall(), first.wide() / 1.2), tall(left), .03);
        assertEquals("pose:battle-standing", left.stance);
        // Il est tourné vers l'autre et vers la caméra : à mi-chemin entre le nord et l'ouest.
        Vec look = Vec.heading(left.yaw);
        assertTrue(look.x() < -.5 && look.z() < -.5, look.toString());
        assertSame(left, s.figure());
        // Tout s'annule d'un coup ; la vue d'avant se retrouve à part.
        assertTrue(s.canUnframe());
        s.unframe();
        assertTrue(before.same(s.scene.camera));
        s.undo(true);
        assertEquals(0, s.scene.figures.size());
        s.undo(false);
        assertEquals(2, s.scene.figures.size());
    }

    @Test
    void theChosenOnesComeAsTheyAre() {
        Studio s = studio();
        Figure onix = s.add("pokemon:onix"), me = s.add("player:Yann");
        onix.stance = "WALK";
        onix.x = 50;
        me.x = 52;
        me.limb(Poses.HEAD, new Limb(5, 0, 0));
        s.select(onix.id);
        s.also.add(me.id);
        s.arrange("layout:giant");
        assertEquals(2, s.scene.figures.size());
        // Le joueur garde sa pose, et le visage de son skin.
        assertEquals(5, me.limb(Poses.HEAD).rx);
        assertTrue(me.limb(Poses.RIGHT_ARM).neutral());
        assertNull(me.face);
        assertEquals("WALK", onix.stance);
        assertEquals(1, me.scale, 1e-6);
        assertEquals(Layouts.of("giant").places().getLast().tall(), tall(onix), .1);
        // La scène se monte là où ils étaient.
        assertEquals(51 - Layouts.of("giant").places().getFirst().right(), me.x, .01);

        // Sans eux : ils restent là, et deux autres arrivent.
        s.settings.layoutChosen = false;
        s.arrange("layout:giant");
        assertEquals(4, s.scene.figures.size());
        // Ceux qui sont arrivés ont la pose du rôle.
        assertFalse(s.scene.figures.get(2).limb(Poses.RIGHT_ARM).neutral());
    }

    @Test
    void noExpressionUnlessAsked() {
        Studio s = studio();
        for (String name : Layouts.names()) {
            s.arrange(name);
            assertTrue(s.scene.figures.stream().allMatch(f -> f.face == null), name);
        }
        // Demandée, elle arrive ; mais personne ne perd celle qu'il a déjà.
        s = studio();
        s.settings.layoutFaces = true;
        s.arrange("layout:giant");
        Figure me = s.scene.figures.stream().filter(Figure::isPlayer).findFirst().orElseThrow();
        assertNotNull(me.face);
        s = studio();
        s.settings.layoutFaces = true;
        Figure happy = s.add("player:Yann");
        happy.face = Mood.HAPPY.face(null);
        Face own = happy.face;
        s.select(happy.id);
        s.arrange("layout:giant");
        assertSame(own, happy.face);
    }

    @Test
    void tryingAnotherTakesThePlaceOfTheFirst() {
        Studio s = studio();
        s.arrange("layout:choice");
        PhotoScene.Shot first = s.scene.camera;
        s = studio();
        PhotoScene.Shot view = s.scene.camera.copy();
        s.arrange("layout:duel");
        // Dracaufeu est choisi pour être réglé, pas pour jouer dans la suivante.
        assertNotNull(s.figure());
        assertEquals(List.of(), s.picked());
        s.arrange("layout:choice");
        assertEquals(4, s.scene.figures.size());
        assertTrue(s.scene.figures.stream().noneMatch(f -> f.hidden));
        assertEquals("photostudio.layout.done", s.notice);
        // Au même endroit que si on avait commencé par elle, et la vue d'avant est toujours celle du joueur.
        assertTrue(first.same(s.scene.camera));
        s.unframe();
        assertTrue(view.same(s.scene.camera));
        // Le duel revient d'un coup, et laisse encore sa place.
        s.undo(true);
        assertEquals(List.of("pokemon:charizard", "pokemon:blastoise"), s.scene.figures.stream().map(f -> f.role).toList());
        s.arrange("layout:throw");
        assertEquals(2, s.scene.figures.size());
        assertTrue(s.scene.figures.getLast().isBall());
    }

    @Test
    void whatWasTouchedIsHiddenNotLost() {
        Studio s = studio();
        s.arrange("layout:duel");
        Figure left = s.scene.figures.getFirst(), right = s.scene.figures.getLast();
        right.scale *= 1.2f;
        s.arrange("layout:choice");
        assertFalse(s.scene.figures.contains(left));
        assertTrue(right.hidden);
        assertEquals(5, s.scene.figures.size());
        assertEquals("photostudio.layout.hid", s.notice);
        s.undo(true);
        assertEquals(2, s.scene.figures.size());
        assertTrue(s.scene.figures.stream().noneMatch(f -> f.hidden));

        // Un effet posé sur quelqu'un compte aussi.
        s = studio();
        s.arrange("layout:duel");
        left = s.figure();
        Figure shine = s.add("attack:effect_shiny");
        s.link(shine, left.id, 0);
        s.arrange("layout:choice");
        assertTrue(left.hidden && shine.hidden);
        assertEquals(6, s.scene.figures.size());
    }

    @Test
    void replacingTheFirstOneIsChoosingHim() {
        Studio s = studio();
        s.arrange("layout:duel");
        Figure left = s.figure();
        left.role = "pokemon:onix";
        assertEquals(List.of(left), s.picked());
        s.arrange("layout:giant");
        assertEquals(2, s.scene.figures.size());
        assertTrue(s.scene.figures.contains(left) && !left.hidden);
        // Il l'est aussi d'un clic, sans rien changer.
        s = studio();
        s.arrange("layout:duel");
        s.select(s.selected);
        assertEquals(List.of(s.figure()), s.picked());
    }

    @Test
    void hisOwnSceneIsHiddenButNotTheDecor() {
        Studio s = studio();
        Figure throne = s.add("block:stone"), mine = s.add("pokemon:pikachu"), flame = s.add("attack:flamethrower"), dust = s.add("attack:effect_dust");
        flame.from = mine.id;
        dust.from = dust.to = 0;
        s.select(0);
        s.arrange("layout:duel");
        assertEquals(6, s.scene.figures.size());
        assertTrue(mine.hidden && flame.hidden && dust.hidden);
        assertFalse(throne.hidden);
        // Choisi, il revient avec son attaque.
        s.select(mine.id);
        s.arrange("layout:duel");
        assertFalse(mine.hidden || flame.hidden);
        assertTrue(dust.hidden);
        assertEquals(5, s.scene.figures.size());
    }

    @Test
    void theChosenOnesPlayInTheNextOneToo() {
        Studio s = studio();
        Figure onix = s.add("pokemon:onix"), me = s.add("player:Yann");
        s.toggle(onix.id);
        s.arrange("layout:giant");
        assertEquals(List.of(me, onix), s.chosen());
        s.arrange("layout:facing");
        assertEquals(List.of(me, onix), s.chosen());
        assertEquals(List.of(onix, me), s.scene.figures);

        // Trop nombreux : ceux qui n'ont pas de place s'en vont, et ne sont plus choisis.
        s = studio();
        s.arrange("layout:choice");
        onix = s.add("pokemon:onix");
        s.selectAll();
        assertEquals(5, s.picked().size());
        s.arrange("layout:duel");
        assertEquals(List.of("pokemon:bulbasaur", "pokemon:onix"), s.scene.figures.stream().map(f -> f.role).toList());
        assertSame(onix, s.figure());
        assertEquals(1, s.also.size());
    }

    @Test
    void theOthersCanStay() {
        Studio s = studio();
        s.settings.layoutAlone = false;
        Figure mine = s.add("pokemon:pikachu");
        s.select(0);
        s.arrange("layout:duel");
        double z = s.scene.figures.getLast().z;
        s.arrange("layout:duel");
        assertEquals(5, s.scene.figures.size());
        assertTrue(s.scene.figures.stream().noneMatch(f -> f.hidden));
        // La seconde ne se monte pas dans la première.
        assertTrue(Math.abs(s.scene.figures.getLast().z - z) > 5);
        assertFalse(mine.hidden);
    }

    @Test
    void theCameraCanStay() {
        Studio s = studio();
        s.settings.layoutCamera = false;
        PhotoScene.Shot before = s.scene.camera.copy();
        s.arrange("layout:choice");
        assertTrue(before.same(s.scene.camera));
        assertFalse(s.canUnframe());
        assertEquals(4, s.scene.figures.size());
    }

    @Test
    void inACaveEverythingShrinksTogether() {
        Studio s = studio();
        s.arrange("layout:giant");
        float[] open = new Boxes(List.of(s.scene.figures.getLast())).see(s.scene.camera);
        double free = tall(s.scene.figures.getLast());
        s = studio();
        roof = GROUND + 4;
        s.arrange("layout:giant");
        Figure giant = s.scene.figures.getLast();
        assertTrue(tall(giant) < 4.6 && tall(giant) > 3, "" + tall(giant));
        assertEquals(tall(giant) / free, s.scene.figures.getFirst().scale, .001);
        // L'image est la même.
        float[] cave = new Boxes(List.of(giant)).see(s.scene.camera);
        for (int i = 0; i < 4; i++) assertEquals(open[i], cave[i], .002);
        assertEquals(giant.scale, giant.room[2], 1e-6);
    }

    @Test
    void theNextOneKeepsTheSize() {
        Studio s = studio();
        s.arrange("layout:giant");
        Figure giant = s.scene.figures.getLast();
        double was = tall(giant);
        giant.role = "pokemon:onix";
        s.refill(giant);
        assertEquals(was, tall(giant), .1);
        // Agrandi à la main, puis remplacé : sa place a grandi avec lui.
        giant.scale *= 1.5f;
        giant.role = "pokemon:pikachu";
        s.refill(giant);
        assertEquals(was * 1.5, tall(giant), .1);
        // Trop long : c'est la largeur de la place qui compte.
        giant.role = "pokemon:wailord";
        s.refill(giant);
        assertEquals(Layouts.of("giant").places().getLast().wide() * 1.5, 12 * giant.scale, .2);
        s.keepRoom(giant, false);
        assertNull(giant.room);
        float scale = giant.scale;
        giant.role = "pokemon:onix";
        s.refill(giant);
        assertEquals(scale, giant.scale);
        // On peut aussi le demander pour n'importe qui.
        s.keepRoom(giant, true);
        was = tall(giant);
        giant.role = "pokemon:pikachu";
        s.refill(giant);
        assertEquals(was, tall(giant), .1);
    }

    @Test
    void aSceneKeepsIt() {
        Studio s = studio();
        s.arrange("layout:throw");
        PhotoScene read = PhotoScene.fromJson(s.scene.toJson());
        assertEquals("flying", read.figures.getLast().stance);
        assertTrue(read.figures.getLast().y > GROUND + 1);
        assertEquals(3, read.figures.getLast().room.length);
    }
}
