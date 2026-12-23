package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Ease;
import io.github.yanney.photostudio.math.Vec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Qui fait partie d'un temps fort, et d'où le photographier. */
class ScoutTest {
    private static Scout.Seen seen(String role, String name, Scout.Part part, double x, double z) {
        Figure f = new Figure();
        f.role = role;
        f.x = x;
        f.y = 64;
        f.z = z;
        return new Scout.Seen(f, name, part);
    }

    private static Highlight highlight(Highlight.Kind kind, String name, Vec star, Vec... team) {
        return new Highlight(kind, name, 100, 100, star, List.of(team));
    }

    private static List<String> roles(Highlight h, Scout.Seen... all) {
        return Scout.actors(h, List.of(all)).stream().map(f -> f.role).toList();
    }

    private static final Scout.Seen SELF = seen("player:Yann", "Yann", Scout.Part.SELF, 0, 0);

    @Test
    void theShinyIsTheSubject() {
        Scout.Seen wild = seen("pokemon:pikachu", "Pikachu", Scout.Part.OTHER, 1, 3), shiny = seen("pokemon:pikachu shiny", "Pikachu", Scout.Part.OTHER, 9, 9);
        Scout.Seen cow = seen("mob:cow", "Vache", Scout.Part.OTHER, 2, 2), friend = seen("player:Ami", "Ami", Scout.Part.PLAYER, 5, 0), far = seen("player:Loin", "Loin", Scout.Part.PLAYER, 40, 0);
        Scout.Seen mine = seen("pokemon:charmander", "Salamèche", Scout.Part.PARTNER, -2, 1);
        // Les passants restent dehors, même plus proches que lui.
        assertEquals(List.of("pokemon:pikachu shiny", "player:Yann", "pokemon:charmander", "player:Ami"),
                roles(highlight(Highlight.Kind.SHINY, "Shiny Pikachu", new Vec(1, 64, 3)), SELF, wild, cow, mine, friend, far, shiny));
    }

    @Test
    void theLongestNameWins() {
        Scout.Seen mew = seen("pokemon:mew", "Mew", Scout.Part.OTHER, 1, 1), mewtwo = seen("pokemon:mewtwo", "Mewtwo", Scout.Part.OTHER, 9, 9);
        assertEquals("pokemon:mewtwo", roles(highlight(Highlight.Kind.LEGENDARY, "Légendaire Mewtwo", null), SELF, mew, mewtwo).getFirst());
    }

    @Test
    void aBattleHasTwoSides() {
        Scout.Seen mine = seen("pokemon:snorlax", "Ronflex", Scout.Part.PARTNER, 2, 0), foe = seen("pokemon:snorlax", "Ronflex", Scout.Part.OTHER, 8, 0);
        Scout.Seen trainer = seen("mob:cobblemon:npc", "AI Man", Scout.Part.TRAINER, 13, 0), other = seen("mob:cobblemon:npc", "Passant", Scout.Part.TRAINER, 60, 0), idle = seen("pokemon:eevee", "Évoli", Scout.Part.PARTNER, 0, 3);
        // Son propre Ronflex n'est pas celui du repère.
        assertEquals(List.of("8.0", "2.0", "0.0", "13.0"), Scout.actors(highlight(Highlight.Kind.KO, "K.O. Ronflex", new Vec(8, 64, 0), new Vec(2, 64, 0), new Vec(8, 64, 0)), List.of(SELF, mine, idle, foe, trainer, other)).stream().map(f -> String.valueOf(f.x)).toList());
    }

    @Test
    void theBallComesWithTheCapture() {
        Scout.Seen wild = seen("pokemon:pidgey", "Roucool", Scout.Part.OTHER, 0, 20), ball = seen("ball:great_ball", "Super Ball", Scout.Part.BALL, 0, 13), lost = seen("ball:poke_ball", "Poké Ball", Scout.Part.BALL, 40, 0);
        Vec there = new Vec(0, 64, 20);
        // Trop loin de celui qui la lance, mais près du Pokémon.
        assertEquals(List.of("pokemon:pidgey", "player:Yann", "ball:great_ball"), roles(highlight(Highlight.Kind.CAPTURE, "Capture Roucool", there), SELF, wild, ball, lost));
        assertEquals(List.of("pokemon:pidgey", "player:Yann"), roles(highlight(Highlight.Kind.SHINY, "Shiny Roucool", there), SELF, wild, ball, lost));
        // Une Ball qui n'a rien touché, même là où il regardait, n'est pas le sujet.
        assertEquals(List.of("player:Yann", "ball:poke_ball"), roles(highlight(Highlight.Kind.MISS, "Ball ratée", new Vec(0, 64, 6)), SELF, seen("ball:poke_ball", "Poké Ball", Scout.Part.BALL, 0, 6)));
    }

    @Test
    void someoneIsAlwaysThere() {
        Scout.Seen sheep = seen("mob:sheep", "Mouton", Scout.Part.OTHER, 1, 1);
        assertEquals(List.of("player:Yann"), roles(highlight(Highlight.Kind.DEATH, "Mort", new Vec(1, 64, 1)), SELF, sheep));
        assertEquals(List.of("mob:sheep"), roles(highlight(Highlight.Kind.MARK, "", null), sheep));
        assertEquals(List.of(), roles(highlight(Highlight.Kind.MARK, "", null)));
        // Un repère sans nom : celui que le joueur regardait.
        assertEquals(List.of("mob:sheep", "player:Yann"), roles(highlight(Highlight.Kind.MARK, "", new Vec(1, 64, 1)), SELF, sheep));
    }

    /** Un monde vide, avec un mur qui bouche tout d'un côté. */
    private static Fit.Eye eye(double wall) {
        return new Fit.Eye() {
            @Override
            public float[] see(PhotoScene.Shot s) {
                return new float[] {0, 0, 1, 1};
            }

            @Override
            public double free(Vec from, Vec to) {
                return to.z() <= wall ? 1 : Math.clamp((wall - from.z()) / (to.z() - from.z()), 0, 1);
            }

            @Override
            public Vec middle() {
                return new Vec(0, 65, 0);
            }

            @Override
            public double size() {
                return 2;
            }
        };
    }

    @Test
    void theFacesAreSeen() {
        // Deux amis côte à côte tournés vers le sud : la caméra regarde vers le nord.
        List<Scout.Body> two = List.of(new Scout.Body(new Vec(-1, 65, 0), 1, 0, 1.3), new Scout.Body(new Vec(1, 65, 0), 1, 0, 1));
        List<PhotoScene.Shot> all = Scout.angles(two, 16 / 9., eye(1000));
        assertTrue(Math.abs(Ease.wrap(all.getFirst().yaw - 180)) <= 30, "yaw " + all.getFirst().yaw);
        assertTrue(all.getFirst().z > 2);
        // Chaque angle proposé change vraiment la photo.
        for (int i = 0; i < all.size(); i++) for (int j = 0; j < i; j++) assertTrue(Math.abs(Ease.wrap(all.get(i).yaw - all.get(j).yaw)) >= 45);
        assertTrue(all.size() >= 4);
        // Un mur juste devant eux : la photo se prend d'ailleurs.
        assertTrue(Scout.angles(two, 16 / 9., eye(1)).getFirst().z <= 1);
    }

    @Test
    void nobodyHidesAnother() {
        // L'un derrière l'autre, face à face : de côté, on voit les deux.
        List<Scout.Body> two = List.of(new Scout.Body(new Vec(0, 65, 4), 1.5, 180, 1.3), new Scout.Body(new Vec(0, 65, -4), 1.5, 0, 1));
        float yaw = Scout.angles(two, 16 / 9., eye(1000)).getFirst().yaw;
        assertTrue(Math.abs(Ease.wrap(yaw)) > 25 && Math.abs(Ease.wrap(yaw)) < 155, "yaw " + yaw);
        // Un géant devant deux petits, tous tournés pareil : la caméra se décale assez pour qu'ils dépassent de lui.
        List<Scout.Body> line = List.of(new Scout.Body(new Vec(0, 66, 4), 1.6, 0, 1.3), new Scout.Body(new Vec(.6, 64.3, -1), .3, 0, 1), new Scout.Body(new Vec(0, 65, -4), 1, 0, 1));
        yaw = Scout.angles(line, 16 / 9., eye(1000)).getFirst().yaw;
        assertTrue(Math.abs(Ease.wrap(yaw)) >= 100 && Math.abs(Ease.wrap(yaw)) <= 150, "yaw " + yaw);
        assertTrue(Scout.angles(line, 16 / 9., eye(1000)).size() >= 4);
    }

    @Test
    void theSubjectComesFirst() {
        // Un petit Pokémon et celui qui le trouve se regardent : on le voit lui de face, pas de derrière son dos.
        List<Scout.Body> two = List.of(new Scout.Body(new Vec(0, 64.3, 3), .35, 180, 1.3), new Scout.Body(new Vec(0, 65, -3), 1, 0, 1));
        PhotoScene.Shot first = Scout.angles(two, 16 / 9., eye(1000)).getFirst();
        double turn = Math.abs(Ease.wrap(new Vec(first.x, 0, first.z).sub(new Vec(0, 0, 3)).yaw() - 180));
        assertTrue(turn <= 90, "yaw " + first.yaw + " tour " + turn);
    }
}
