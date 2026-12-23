package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.Film;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Les parties filmées, telles que Flashback et le mod B-roll les laissent sur le disque. */
class ReelTest {
    private static final String ID = "11111111-2222-3333-4444-555555555555";

    @TempDir
    Path profile;

    /** Le joueur en 0, et ce qu'il regarde à cette distance. */
    private static String glance(int tick, double apart) {
        return "{\"s\":{\"tick\":" + tick + ",\"eye\":{\"x\":0,\"y\":64,\"z\":0}" + (apart > 0 ? ",\"other\":{\"x\":0,\"y\":64,\"z\":" + apart + "}" : "") + "}}";
    }

    private static String round(int tick, boolean friend, boolean foe) {
        String a = "{\"ally\":true,\"at\":{\"eye\":{\"x\":2,\"y\":64,\"z\":0}}}", b = "{\"ally\":false,\"at\":{\"eye\":{\"x\":8,\"y\":64,\"z\":0}}}";
        return "{\"b\":{\"tick\":" + tick + ",\"bodies\":[" + (friend ? a : "") + (friend && foe ? "," : "") + (foe ? b : "") + "]}}";
    }

    private Reel only() {
        var all = Reel.read(profile, "", Map.of());
        assertEquals(1, all.size());
        return all.values().iterator().next();
    }

    private static Highlight named(Reel r, String name) {
        return r.highlights().stream().filter(h -> h.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void aGameShowsWhatHappenedInIt() throws IOException {
        Film.replay(profile, "2026-12-23T10_29_16.zip", "{\"uuid\":\"" + ID + "\",\"name\":\"Unnamed\",\"world_name\":\"Mon île\",\"total_ticks\":4000,\"markers\":{"
                + "\"302\":{\"description\":\"Shiny Pikachu\",\"colour\":1},"
                + "\"900\":{\"description\":\"Ma cabane\",\"colour\":2},"
                + "\"950\":{\"description\":\"Changed Dimension\"},"
                + "\"960\":{\"description\":\"À couper\",\"colour\":" + 0xD22C36 + "},"
                + "\"zéro\":{\"description\":\"cassé\"}}}");
        Film.journal(profile, ID, Film.mark("SHINY", "Shiny Pikachu", 300, -1, -1), Film.mark("CUT", "À couper", 1000, 960, 1000), Film.mark("DEATH", "Mort", 2000, -1, -1), "{\"t\":{\"tick\":3,\"time\":1}}", "{\"m\":{\"kind\":\"SHI");
        Reel r = only();
        assertEquals("Mon île", r.title());
        assertEquals(LocalDateTime.of(2026, 12, 23, 10, 29, 16), r.when());
        // Le repère du mod B-roll et sa note ne font qu'un, et un passage à couper n'est pas un souvenir.
        assertEquals(List.of("Shiny Pikachu", "Ma cabane", "Mort"), r.highlights().stream().map(Highlight::name).toList());
        assertEquals(List.of(Highlight.Kind.SHINY, Highlight.Kind.MARK, Highlight.Kind.DEATH), r.highlights().stream().map(Highlight::kind).toList());
        assertEquals(ID + "-300", r.key(r.highlights().getFirst()));
    }

    @Test
    void thePhotoIsTakenWhenThereIsSomethingToSee() throws IOException {
        Film.replay(profile, "a.zip", "{\"uuid\":\"" + ID + "\",\"name\":\"Le grand jour\",\"total_ticks\":5000}");
        Film.journal(profile, ID, Film.mark("SHINY", "Shiny Pikachu", 300, -1, -1), Film.mark("CAPTURE", "Capture Pikachu", 600, -1, -1), Film.mark("KO", "K.O. Ronflex", 1500, -1, -1), Film.mark("BATTLE", "Combat contre Ronflex", 1600, 1000, 1600),
                Film.mark("SHINY", "Shiny Mew", 4990, -1, -1),
                Film.mark("CAPTURE", "Capture Mew", 3000, -1, -1), Film.mark("MISS", "Ball ratée : Mew", 3500, -1, -1), Film.mark("MISS", "Ball ratée", 3600, -1, -1),
                // Le shiny apparaît trop près, puis recule. Le joueur regarde encore l'endroit de la capture alors qu'il n'est déjà plus visible.
                glance(300, 1), glance(320, 2), glance(340, 6), glance(420, 5), glance(560, 5), glance(580, 0),
                round(1000, true, false), round(1020, true, true), round(1040, true, true), round(1060, true, true), round(1080, true, true), round(1480, true, true), round(1495, true, true), round(1520, true, false));
        Reel r = only();
        assertEquals("Le grand jour", r.title());
        assertEquals(340, named(r, "Shiny Pikachu").shot());
        assertEquals(6, named(r, "Shiny Pikachu").star().z());
        // Avant que la Ball l'avale, tombe et remue.
        assertEquals(420, named(r, "Capture Pikachu").shot());
        assertEquals(5, named(r, "Capture Pikachu").star().z());
        assertEquals(2820, named(r, "Capture Mew").shot());
        assertEquals(3510, named(r, "Ball ratée : Mew").shot());
        assertEquals(3580, named(r, "Ball ratée").shot());
        // Le combat deux secondes après l'entrée des deux camps, le K.O. juste avant la chute.
        assertEquals(1060, named(r, "Combat contre Ronflex").shot());
        assertEquals(1480, named(r, "K.O. Ronflex").shot());
        assertEquals(8, named(r, "K.O. Ronflex").star().x());
        assertEquals(2, named(r, "K.O. Ronflex").team().size());
        // Jamais après la fin de la partie.
        assertTrue(named(r, "Shiny Mew").shot() < 5000);
    }

    @Test
    void anUnreadableGameIsOnlyReadOnce() throws IOException {
        Path broken = Files.createDirectories(profile.resolve(Reel.REPLAYS)).resolve("cassé.zip");
        Files.writeString(broken, "pas un zip");
        Film.replay(profile, "sans-numero.zip", "{\"uuid\":\"../../ailleurs\",\"markers\":{\"5\":{\"description\":\"Piège\"}}}");
        var first = Reel.read(profile, "", Map.of());
        assertEquals(2, first.size());
        // Un numéro qui n'en est pas un ne doit pas servir de nom de fichier.
        for (Reel r : first.values()) assertTrue(r.highlights().isEmpty() && r.id().isEmpty());
        var again = Reel.read(profile, "", first);
        for (String key : first.keySet()) assertSame(first.get(key), again.get(key));
        assertTrue(Reel.read(profile.resolve("rien"), "", Map.of()).isEmpty());
    }

    @Test
    void aGameOnlyOpensWhereItsModsAre() throws IOException {
        Film.replay(profile, "a.zip", "{\"uuid\":\"" + ID + "\",\"version_string\":\"1.21.1\",\"markers\":{\"5\":{\"description\":\"Ici\"}},\"modVersions\":{\"cobblemon\":\"1.8.4+1.21.1\",\"meubles\":\"2.0\",\"sodium\":\"0.6\"},"
                + "\"customNamespacesForRegistries\":{\"minecraft:item\":[\"cobblemon\",\"meubles\"],\"minecraft:block\":[\"cobblemon\"]}}");
        Reel r = only();
        Map<String, Set<String>> content = Map.of("minecraft:item", Set.of("cobblemon", "meubles", "autre"), "minecraft:block", Set.of("cobblemon", "meubles"));
        // Un mod de plus ne gêne pas, ni un mod sans contenu qui a changé de version.
        assertEquals(new Reel.Check(Reel.State.READY, List.of()), r.check(new Reel.Installed(Map.of("minecraft", "1.21.1", "cobblemon", "1.8.4+1.21.1", "meubles", "2.0", "sodium", "0.8"), content)));
        assertEquals(new Reel.Check(Reel.State.RISKY, List.of("meubles")), r.check(new Reel.Installed(Map.of("minecraft", "1.21.1", "cobblemon", "1.8.4+1.21.1", "meubles", "2.1"), content)));
        assertEquals(new Reel.Check(Reel.State.WRONG, List.of("cobblemon 1.8.4")), r.check(new Reel.Installed(Map.of("minecraft", "1.21.1", "cobblemon", "1.7.3+1.21.1", "meubles", "2.0"), content)));
        assertEquals(new Reel.Check(Reel.State.WRONG, List.of("meubles")), r.check(new Reel.Installed(Map.of("minecraft", "1.21.1", "cobblemon", "1.8.4+1.21.1"), Map.of("minecraft:item", Set.of("cobblemon"), "minecraft:block", Set.of("cobblemon")))));
    }

    @Test
    void theOtherProfilesAreFoundToo() throws IOException {
        Path home = profile.resolve("maison"), data = home.resolve("donnees"), shelf = data.resolve("ModrinthApp/profiles");
        Path here = Files.createDirectories(shelf.resolve("apres"));
        Files.createDirectories(shelf.resolve("sans-replay/mods"));
        Path film = Files.createDirectories(shelf.resolve("tournage").resolve(Reel.REPLAYS)).getParent().getParent();
        Path lunar = Files.createDirectories(home.resolve(".lunarclient/profiles/one-block").resolve(Reel.REPLAYS)).getParent().getParent();
        Path plain = Files.createDirectories(data.resolve(".minecraft").resolve(Reel.REPLAYS)).getParent().getParent();
        assertEquals(List.of(here, film, lunar, plain), Profiles.all(here, home, data));
        assertEquals(List.of(film, lunar, plain), Profiles.all(film, home, data));
    }

    @Test
    void aNameIsFoundInAPhrase() {
        assertTrue(Names.holds("Shiny Évoli", "evoli"));
        assertTrue(!Names.holds("Shiny Mewtwo", "Mew") && !Names.holds("Mort", ""));
        Map<String, String> known = Map.of("mew", "pokemon:mew", "mewtwo", "pokemon:mewtwo", "m. mime", "pokemon:mrmime", "mime jr.", "pokemon:mimejr", "ronflex", "pokemon:snorlax");
        assertEquals("pokemon:mewtwo", Names.within("Légendaire Mewtwo", known));
        assertEquals("pokemon:mrmime", Names.within("K.O. M. Mime", known));
        assertEquals("", Names.within("Combat contre AI Man", known));
        assertEquals("", Names.within("", known));
    }
}
