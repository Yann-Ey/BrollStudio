package io.github.yanney.brollstudio.sort;

import io.github.yanney.brollstudio.camera.CameraPose;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.sort.Card.Choice;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SortTest {
    private static final double WIDE = 16.0 / 9;
    private static final Subject PLAYER = new Subject(new Vec(0, 0, 0), .6, 1.8, 0);

    private static Quality.Look from(double x, double y, double z, double yaw, double pitch) {
        return Quality.look(new CameraPose(new Vec(x, y, z), yaw, pitch, 60), WIDE, PLAYER, (a, b) -> 1);
    }

    @Test
    void subjectIsMeasuredWhereItIsDrawn() {
        // Au nord du joueur, regard vers le sud : il est au milieu.
        Quality.Look middle = from(0, .9, -4, 0, 0);
        assertEquals(1.8 / (2 * 3.7 * Math.tan(Math.toRadians(30))), middle.height(), .01);
        assertEquals(1, middle.inside(), 1e-6);
        assertTrue(from(0, .9, -20, 0, 0).height() < .1);
        // La caméra tourne à droite, il sort à gauche ; vers le ciel, il sort en bas ; derrière, il n'y est pas.
        assertTrue(from(0, .9, -4, 60, 0).inside() < .1);
        assertTrue(from(0, .9, -4, 0, -40).inside() < .3);
        assertEquals(0, from(0, .9, -4, 180, 0).inside());
        assertTrue(from(0, 8, -4, 0, 60).inside() > .99, "vu de haut, regard baissé");
        assertTrue(from(4, .9, 0, 90, 0).inside() > .99, "vu de l'est, regard vers l'ouest");
        assertTrue(Quality.look(new CameraPose(new Vec(0, 1, -4), 0, 0, 60), WIDE, PLAYER, (a, b) -> .5).blocked());
        assertFalse(Quality.look(new CameraPose(new Vec(0, 1, -4), 0, 0, 60), WIDE, PLAYER, (a, b) -> b.y() > 1 ? 1 : .5).blocked(), "sa tête dépasse");
    }

    private static List<Quality.Look> looks(int n, Quality.Look l) {
        return new ArrayList<>(Collections.nCopies(n, l));
    }

    /** Autant d'images que de nombres, chacun la part de cases noires. */
    private static List<byte[]> light(double... dark) {
        List<byte[]> all = new ArrayList<>();
        for (double d : dark) {
            byte[] cells = new byte[Quality.COLUMNS * Quality.ROWS];
            Arrays.fill(cells, (byte) 200);
            Arrays.fill(cells, 0, (int) (cells.length * d), (byte) 2);
            all.add(cells);
        }
        return all;
    }

    @Test
    void badShotsAreRecognised() {
        Quality.Look good = new Quality.Look(.4, 1, false), tiny = new Quality.Look(.03, 1, false), out = new Quality.Look(.5, .2, false), behind = new Quality.Look(.4, 1, true);
        List<byte[]> day = light(0, 0, 0);
        assertEquals(List.of(), Quality.judge(looks(60, good), day));
        assertEquals(List.of(Fault.SMALL), Quality.judge(looks(60, tiny), day));
        assertEquals(List.of(Fault.CUT), Quality.judge(looks(60, out), day));
        assertEquals(List.of(Fault.HIDDEN), Quality.judge(looks(60, behind), day));
        List<Quality.Look> end = looks(50, good);
        end.addAll(looks(10, tiny));
        assertEquals(List.of(), Quality.judge(end, day), "une chute finit en petit, c'est voulu");
        List<Quality.Look> start = looks(3, behind);
        start.addAll(looks(60, good));
        assertEquals(List.of(Fault.HIDDEN), Quality.judge(start, day), "on doit le voir dès la première image");
        List<Quality.Look> caught = looks(30, good);
        caught.addAll(looks(40, null));
        assertEquals(List.of(), Quality.judge(caught, day), "capturé, il disparaît");
        assertEquals(List.of(Fault.HIDDEN), Quality.judge(looks(40, null), day));
    }

    @Test
    void flickeringGroundIsNotANight() {
        List<Quality.Look> good = looks(8, new Quality.Look(.4, 1, false));
        assertEquals(List.of(Fault.FLICKER), Quality.judge(good, light(0, 0, .5, .5, 0, 0, .5, .5)));
        assertEquals(List.of(), Quality.judge(good, light(.5, .5, .55, .6, .6, .55, .5, .5)), "la nuit, ou l'espace");
        assertEquals(List.of(), Quality.judge(good, light(0, 0, 0, 0, .5, .5, .5, .5)), "la caméra entre dans une grotte");
        assertEquals(List.of(Fault.BLACK), Quality.judge(good, light(1, 1, 1, 1)));
        assertEquals(List.of(), Quality.judge(List.of(), light(0, .3, .3, 0, 0, .3)), "un combat change de place");
    }

    @Test
    void picturesBecomeSheets(@TempDir Path folder) throws Exception {
        Path pictures = Files.createDirectories(folder.resolve("images"));
        for (int i = 0; i < 70; i++) {
            BufferedImage one = new BufferedImage(Reel.WIDTH, Reel.HEIGHT, BufferedImage.TYPE_INT_RGB);
            var g = one.createGraphics();
            g.setColor(i == 67 ? Color.BLACK : Color.WHITE);
            g.fillRect(0, 0, Reel.WIDTH, Reel.HEIGHT);
            g.dispose();
            ImageIO.write(one, "png", pictures.resolve("%04d.png".formatted(i)).toFile());
        }
        Reel.Packed p = Reel.pack(pictures, folder, 3);
        assertEquals(70, p.frames());
        assertEquals(2, p.sheets());
        assertTrue(Files.notExists(pictures), "les images seules sont effacées");
        assertEquals(0, p.light().get(67)[0]);
        assertEquals((byte) 255, p.light().get(66)[143]);
        BufferedImage second = ImageIO.read(Reel.sheet(folder, 3, 1).toFile());
        assertEquals(Reel.HEIGHT, second.getHeight(), "une planche s'arrête à sa dernière ligne");
        assertTrue((second.getRGB(Reel.WIDTH * 3 / 2, 100) & 0xFF) < 10);
        // Six secondes : seize images par seconde. Un combat d'une minute : un résumé.
        assertEquals(16, Reel.fps(6));
        assertEquals(2, Reel.fps(60));
        assertEquals(.25, Reel.fps(1200));
    }

    private static Pile pile(Deck deck, String replay, int cards) {
        Pile p = deck.pile(UUID.randomUUID(), replay);
        for (int i = 0; i < cards; i++) {
            Card c = p.add("Plan " + i, i * 100, i * 100 + 120);
            c.frames = 72;
            c.seconds = 6;
        }
        p.ready = true;
        p.save();
        deck.refresh();
        return p;
    }

    @Test
    void shotsAreSortedOneByOne(@TempDir Path folder) {
        Deck deck = new Deck(folder, 0);
        assertNull(deck.current());
        Pile p = pile(deck, "2026-12-25.zip", 4);
        p.cards.get(1).faults.add(Fault.SMALL);
        deck.refresh();
        deck.open(1000);
        assertEquals("Plan 0", deck.current().card().name);
        assertEquals("Plan 2", deck.following().card().name, "le raté n'est pas montré");
        assertEquals("1/3", deck.position() + "/" + deck.total());
        deck.choose(Choice.LATER, 3000);
        assertEquals("Plan 2", deck.current().card().name);
        assertEquals("1/3", deck.position() + "/" + deck.total());
        deck.choose(Choice.YES, 4000);
        deck.choose(Choice.NO, 500_000);
        assertEquals("Plan 0", deck.current().card().name, "plus tard revient à la fin");
        assertEquals("3/3", deck.position() + "/" + deck.total());
        assertEquals(3000 + 30_000, p.sorting, "parti dix minutes, il ne triait pas");
        deck.undo(500_100);
        assertEquals("Plan 3", deck.current().card().name);
        assertNull(p.cards.get(3).choice);
        deck.choose(Choice.YES, 500_200);
        deck.choose(Choice.YES, 500_300);
        assertNull(deck.current());
        assertEquals(3, deck.count(Card::wanted));
        assertEquals(18, deck.wanted());

        deck.show(Deck.View.ASIDE);
        assertEquals("Plan 1", deck.current().card().name);
        deck.choose(Choice.YES, 500_400);
        assertEquals(4, deck.count(Card::wanted), "un raté se récupère");

        Deck again = new Deck(folder, 0);
        assertEquals(4, again.count(Card::wanted), "le jeu fermé, les choix restent");
        assertEquals(-1, again.estimate(18));
        Pile kept = again.find(p.id);
        kept.exported = 12;
        kept.exporting = 120_000;
        assertEquals(180_000, again.estimate(18));
    }

    @Test
    void refusedShotsCanComeBackAndOldPreviewsGo(@TempDir Path folder) throws Exception {
        Deck deck = new Deck(folder, 0);
        Pile p = pile(deck, "a.zip", 1);
        Card c = p.cards.getFirst();
        c.sheets = 1;
        Path sheet = Files.writeString(p.sheets(c).getFirst(), "image");
        deck.choose(Choice.NO, 1);
        assertFalse(p.open());
        deck.show(Deck.View.REFUSED);
        assertEquals(c, deck.current().card());
        deck.show(Deck.View.NEW);
        assertNull(deck.current());
        long week = System.currentTimeMillis() + 8L * 24 * 3600 * 1000;
        new Deck(folder, System.currentTimeMillis());
        assertTrue(Files.exists(sheet));
        Deck later = new Deck(folder, week);
        assertTrue(Files.notExists(sheet));
        assertEquals(Choice.NO, later.find(p.id).cards.getFirst().choice);
    }

    private static Card shot(Pile p, String name, int start) {
        Card c = p.add(name, start, start + 120);
        c.frames = 72;
        c.seconds = 6;
        return c;
    }

    private static List<String> names(Deck deck) {
        List<String> all = new ArrayList<>();
        while (deck.current() != null) {
            all.add(deck.current().card().name);
            deck.choose(Choice.NO, 0);
        }
        return all;
    }

    @Test
    void theKindOfShotThePlayerKeepsComesFirst(@TempDir Path folder) {
        Deck deck = new Deck(folder, 0);
        Pile old = deck.pile(UUID.randomUUID(), "a.zip");
        for (int i = 0; i < 3; i++) {
            shot(old, "Mort · Vu de haut", i * 1000).choice = Choice.YES;
            shot(old, "Mort · Suivi", i * 1000).choice = Choice.NO;
        }
        Pile p = deck.pile(UUID.randomUUID(), "b.zip");
        shot(p, "Mort · Suivi", 100);
        shot(p, "Chute · Chute", 600);
        shot(p, "Mort · Vu de haut", 110);
        shot(p, "Mort · Suivi", 2000);
        deck.refresh();
        assertEquals(3, deck.count(p.id, 700) + deck.count(p.id, 150));
        assertEquals(List.of("Mort · Vu de haut", "Mort · Suivi", "Chute · Chute", "Mort · Suivi"), names(deck));
    }

    @Test
    void anotherAngleReplacesTheShotOnScreen(@TempDir Path folder) {
        Deck deck = new Deck(folder, 0);
        Pile p = deck.pile(UUID.randomUUID(), "a.zip");
        Card first = shot(p, "Mort · Suivi", 100);
        shot(p, "Chute · Chute", 600);
        p.ready = true;
        deck.refresh();
        assertEquals("Mort", first.moment());
        assertEquals("Suivi", first.angle());
        deck.wish(new Card.Wish("high", -1), 0);
        assertEquals("Chute · Chute", deck.current().card().name, "il attend, on passe au suivant");
        assertTrue(p.open());
        deck.undo(0);
        assertNull(first.wish);
        assertEquals(List.of(), first.tried, "annulé, cet angle pourra revenir");
        deck.wish(new Card.Wish("high", -1), 0);
        Deck again = new Deck(folder, 0);
        assertEquals("high", again.piles().getFirst().cards.getFirst().wish.plan(), "le jeu fermé, la demande reste");
        first.wish = null;
        shot(p, "Mort · Vu de haut", 90).instead = first.number;
        deck.refresh();
        assertEquals(3, deck.waiting(null));
        assertEquals(List.of("Chute · Chute", "Mort · Vu de haut", "Mort · Suivi"), names(deck), "le plan à l'écran ne change pas tout seul, le nouvel angle vient juste après");
    }

    @Test
    void onlyOneGameCanBeSorted(@TempDir Path folder) {
        Deck deck = new Deck(folder, 0);
        Pile a = deck.pile(UUID.randomUUID(), "a.zip"), b = deck.pile(UUID.randomUUID(), "b.zip");
        shot(a, "Mort · Suivi", 100).choice = Choice.YES;
        shot(a, "Chute · Chute", 600);
        shot(b, "Shiny · Orbite", 100);
        deck.sort(b.id);
        assertEquals(1, deck.total());
        assertEquals("Shiny · Orbite", deck.current().card().name);
        deck.show(a.id, 150);
        assertEquals("Mort · Suivi", deck.current().card().name, "depuis le résumé, un plan déjà trié se revoit");
        deck.sort(null);
        assertEquals(2, deck.total());
    }

    @Test
    void aDarkShotIsNotABadOne() {
        assertTrue(Quality.dim(light(.9, .9, .9)));
        assertFalse(Quality.dim(light(0, 0, 0)));
        assertEquals(List.of(), Quality.judge(List.of(), light(.9, .9, .9)));
    }
}
