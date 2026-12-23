package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Une attaque, celui qui la lance et celui qui la reçoit. */
class AttackLinkTest {
    private final PhotoScene scene = new PhotoScene();
    private final Figure dragon = add("pokemon:charizard", 10, 64, 10, 0), mouse = add("pokemon:pikachu", 10, 64, 16, 180), fire = add("attack:flamethrower", 10, 64, 10, 0);

    AttackLinkTest() {
        fire.from = dragon.id;
        fire.to = mouse.id;
        scene.tether();
    }

    private Figure add(String role, double x, double y, double z, float yaw) {
        Figure f = scene.add(new Figure());
        f.role = role;
        f.x = x;
        f.y = y;
        f.z = z;
        f.yaw = yaw;
        return f;
    }

    private static void at(Figure f, double x, double y, double z, float yaw) {
        assertEquals(x, f.x, 1e-6);
        assertEquals(y, f.y, 1e-6);
        assertEquals(z, f.z, 1e-6);
        assertEquals(yaw, f.yaw, 1e-3);
    }

    @Test
    void anAttackFollowsWhoeverLaunchesIt() {
        dragon.x += 3;
        dragon.y += 1;
        scene.tether();
        at(fire, 13, 65, 10, 0);
        // La cible peut bouger sans l'emmener.
        mouse.x += 5;
        scene.tether();
        at(fire, 13, 65, 10, 0);
        // Déplacée à la main, elle garde son écart : un bloc devant, qui tourne avec le lanceur.
        fire.z += 1;
        scene.tether();
        at(fire, 13, 65, 11, 0);
        dragon.yaw = 90;
        scene.tether();
        at(fire, 12, 65, 10, 90);
        // Les deux ensemble, comme quand on déplace un groupe : elle ne fait pas le chemin deux fois.
        dragon.x += 2;
        fire.x += 2;
        scene.tether();
        at(fire, 14, 65, 10, 90);
    }

    @Test
    void aHitFollowsWhoeverTakesIt() {
        Figure hit = add("attack:impact_fire", 10, 64, 16, 180);
        hit.from = dragon.id;
        hit.to = mouse.id;
        assertSame(mouse, scene.anchor(hit));
        scene.tether();
        mouse.z += 2;
        scene.tether();
        at(hit, 10, 64, 18, 180);
        hit.to = 0;
        assertSame(dragon, scene.anchor(hit));
        hit.from = 0;
        assertNull(scene.anchor(hit));
    }

    @Test
    void copiesAreLinkedToCopies() {
        List<Figure> made = scene.copy(List.of(dragon, fire));
        assertEquals(made.get(0).id, made.get(1).from);
        // La cible n'a pas été copiée : c'est toujours la même.
        assertEquals(mouse.id, made.get(1).to);
        assertEquals(dragon.id, fire.from);
        scene.tether();
        made.get(0).x = 100;
        scene.tether();
        assertEquals(100, made.get(1).x, 1e-6);
        assertEquals(10, fire.x);
        // Dans une autre scène, celui qui manque n'est remplacé par personne.
        PhotoScene other = new PhotoScene();
        other.add(new Figure());
        List<Figure> joined = other.join(List.of(dragon.snapshot(), fire.snapshot()));
        assertEquals(joined.get(0).id, joined.get(1).from);
        assertEquals(0, joined.get(1).to);
    }

    @Test
    void anAttackStaysWhenItsLauncherLeaves() {
        scene.figures.remove(dragon);
        scene.unlink();
        assertEquals(0, fire.from);
        assertEquals(mouse.id, fire.to);
        scene.figures.remove(mouse);
        PhotoScene again = PhotoScene.fromJson(scene.toJson());
        assertEquals(0, again.figures.getFirst().to);
        again.figures.getFirst().to = Figure.SPOT;
        again.unlink();
        assertEquals(Figure.SPOT, again.figures.getFirst().to);
    }

    @Test
    void anotherVersionHasItsOwnPlaces() {
        scene.addVariant();
        scene.tether();
        dragon().x = 50;
        scene.tether();
        assertEquals(50, scene.figures.get(2).x);
        scene.toVariant(0);
        scene.tether();
        assertEquals(10, scene.figures.get(2).x);
        // Un point visé déménage avec la scène.
        Figure f = scene.figures.get(2);
        f.to = Figure.SPOT;
        f.aimX = 12;
        PhotoScene.Shot to = new PhotoScene.Shot();
        to.x = 1000;
        scene.moveTo(to);
        scene.tether();
        assertEquals(1010, f.x, 1e-6);
        assertEquals(1012, f.aimX, 1e-6);
    }

    private Figure dragon() {
        return scene.figures.getFirst();
    }

    @Test
    void anAttackHasItsOwnLayerAndNoShadow() {
        PhotoSettings s = new PhotoSettings();
        s.whole = s.empty = s.group = false;
        s.each = s.shadow = true;
        List<Shoot> all = Shoot.plan(s, scene, List.of(PhotoSettings.PLAIN), Figure::title);
        List<Shoot> layers = all.stream().filter(o -> o.kind() == Shoot.Kind.ONE).toList();
        assertEquals(3, layers.size());
        Shoot flames = layers.stream().filter(o -> o.figure() == fire.id).findFirst().orElseThrow();
        assertTrue(layers.stream().allMatch(o -> o == flames || o.who().far() > flames.who().far()));
        assertEquals(List.of(0, dragon.id, mouse.id), all.stream().filter(o -> o.kind() == Shoot.Kind.SHADOW).map(Shoot::figure).toList());
        // Seule, une attaque ne laisse pas d'ombre du tout.
        dragon.hidden = mouse.hidden = true;
        assertFalse(Shoot.plan(s, scene, List.of(PhotoSettings.PLAIN), Figure::title).stream().anyMatch(o -> o.kind() == Shoot.Kind.SHADOW));
        // Dans un clip, elle part de son début, où qu'on l'ait arrêtée.
        fire.moment = 1.5f;
        dragon.moment = 1;
        PhotoScene film = PhotoScene.fromJson(scene.toJson());
        Shoot.advance(scene, film, s, s.clipRate / 2);
        assertEquals(.5f, film.figures.get(2).moment, 1e-3);
        assertEquals(1.5f, film.figures.get(0).moment, 1e-3);
    }
}
