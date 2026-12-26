package io.github.yanney.brollstudio.recap;

import io.github.yanney.brollstudio.moment.Journal;
import io.github.yanney.brollstudio.moment.Kind;
import io.github.yanney.brollstudio.montage.Rushes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RecapTest {
    private static final long T = 1_766_430_000_000L;

    /** Une voix de synthèse : une note et ses harmoniques. */
    private static void say(short[] sound, double from, double seconds, double pitch, double loud) {
        for (int i = (int) (from * Voice.RATE); i < (from + seconds) * Voice.RATE; i++) {
            double t = i / (double) Voice.RATE, v = 0;
            for (int h = 1; h <= 6; h++) v += Math.sin(2 * Math.PI * pitch * h * t) / h;
            sound[i] = (short) (v / 2 * loud * 32000);
        }
    }

    private static Voice.Heard listen(short[] sound) throws Exception {
        byte[] bytes = new byte[sound.length * 2];
        for (int i = 0; i < sound.length; i++) {
            bytes[2 * i] = (byte) sound[i];
            bytes[2 * i + 1] = (byte) (sound[i] >> 8);
        }
        return Voice.listen(new ByteArrayInputStream(bytes));
    }

    @Test
    void aShoutStandsOutOfOrdinaryTalk() throws Exception {
        short[] sound = new short[120 * Voice.RATE];
        // Des phrases calmes, dont la hauteur varie un peu.
        for (int i = 0; i < 38; i++) say(sound, i * 3, 1.6, 120 + i % 5 * 8, .08);
        Voice.Heard calm = listen(sound);
        assertEquals(List.of(), calm.reactions());
        assertTrue(calm.spoken() > 40, "il parle : " + calm.spoken());
        say(sound, 60, 1.6, 380, .6);
        List<Voice.Reaction> all = listen(sound).reactions();
        assertEquals(1, all.size());
        assertEquals(Voice.Sound.SHOUT, all.getFirst().sound());
        assertEquals(60, all.getFirst().at(), .6);
        assertEquals(0, listen(new short[60 * Voice.RATE]).spoken(), "micro débranché");
    }

    private static Journal journal(Path file) throws Exception {
        Files.writeString(file, """
                {"world":"Mon monde"}
                {"t":{"tick":0,"time":%d}}
                {"m":{"kind":"FALL","name":"Chute","tick":200,"from":-1,"to":-1}}
                {"m":{"kind":"SHINY","name":"Shiny Pikachu","tick":400,"from":-1,"to":-1}}
                {"m":{"kind":"FALL","name":"Chute","tick":1200,"from":-1,"to":-1}}
                """.formatted(T));
        return Journal.read(file);
    }

    @Test
    void everythingIsToldInOrderWithTheTimeOfTheVideo(@TempDir Path folder) throws Exception {
        // OBS a démarré cinq secondes avant la partie, et s'est arrêté avant la fin.
        Files.writeString(folder.resolve("rushs.txt"), "%d\t%d\t0\t2700\t%s\n".formatted(T - 5000, T + 40_000, folder.resolve("a - repères.xml")));
        List<Rushes.Rush> rushes = Rushes.read(folder);
        assertEquals(45, rushes.getFirst().seconds(), .01);
        assertEquals(T + 15_000, rushes.getFirst().time(20));
        Journal j = journal(folder.resolve("j.jsonl"));
        var shout = new Reactions.Heard(T + 21_000, false, 1, 80, folder);
        var soft = new Reactions.Heard(T + 11_000, true, 1, 20, folder);
        var before = new Reactions.Heard(T - 3000, false, 1, 90, folder);
        Recap r = Recap.of(j, rushes, List.of(shout, soft, before), h -> h.laugh() ? "rire" : "cri");
        assertEquals("Mon monde", r.world());
        assertEquals(List.of("Chute", "rire", "Shiny Pikachu", "cri", "Chute"), r.entries().stream().map(Recap.Entry::name).toList());
        assertEquals(List.of(false, false, true, true, false), r.entries().stream().map(Recap.Entry::star).toList());
        assertEquals("00:15", Recap.clock(r.entries().getFirst().at()));
        assertNull(r.entries().getLast().video(), "la vidéo était finie");
        assertEquals(Map.of(Kind.FALL, 2, Kind.SHINY, 1, Kind.REACTION, 2), r.counts());

        j.mark(r.entries().getFirst().key(), true);
        j.mark(r.entries().get(2).key(), false);
        Recap again = Recap.of(Journal.read(folder.resolve("j.jsonl")), rushes, List.of(), h -> "");
        assertEquals(List.of(true, false, false), again.entries().stream().map(Recap.Entry::star).toList(), "les étoiles du joueur restent");
    }

    @Test
    void theTextFileIsCompletedOnce() {
        String obs = "REPÈRES DE LA VIDÉO a.mp4\n\n00:00:10 à 00:00:20 | GARDER | Chute\n";
        String once = Recaps.join(obs, "RÉSUMÉ DE LA PARTIE\nun\n");
        assertTrue(once.startsWith(obs));
        assertEquals(once, Recaps.join(once, "RÉSUMÉ DE LA PARTIE\nun\n"));
        assertEquals(once.replace("un\n", "deux\n"), Recaps.join(once, "RÉSUMÉ DE LA PARTIE\ndeux\n"));
    }

    private static String said(List<Ready.Check> all, String key) {
        return all.stream().filter(c -> c.key().equals(key)).map(c -> c.state() + " " + c.say()).findFirst().orElse("");
    }

    @Test
    void whatIsMissingIsSaidBeforeFilming(@TempDir Path folder) throws Exception {
        List<Ready.Check> none = Ready.look(folder, folder, false, true, true, List.of(), -1, T);
        assertEquals("BAD missing", said(none, "replay"));
        assertEquals("BAD unknown", said(none, "obs"));
        assertEquals("", said(none, "mic"), "sans OBS, on ne sait rien du micro");
        String state = "heure\t%d\nenregistre\t1\npause\t0\ndossier\t%s\nmicro\tMicro\nmuet\t0\npiste\t1\n".formatted(T / 1000 - 2, folder.resolve("pas encore créé"));
        Files.writeString(folder.resolve("obs-etat.txt"), state);
        List<Ready.Check> good = Ready.look(folder, folder, true, true, true, List.of(), -1, T);
        assertEquals("GOOD auto", said(good, "replay"));
        assertEquals("GOOD recording", said(good, "obs"));
        assertEquals("GOOD alone", said(good, "mic"));
        assertTrue(said(good, "video").endsWith("hours"));
        assertEquals("CARE silent", said(Ready.look(folder, folder, true, true, true, List.of(), 0, T), "mic"));
        assertEquals("BAD closed", said(Ready.look(folder, folder, true, true, true, List.of(), -1, T + 60_000), "obs"));
        Files.writeString(folder.resolve("obs-etat.txt"), state.replace("muet\t0", "muet\t1"));
        assertEquals("BAD muted", said(Ready.look(folder, folder, true, true, true, List.of(), -1, T), "mic"));
        Files.writeString(folder.resolve("obs-etat.txt"), state.replace("piste\t1", "piste\t-1"));
        assertEquals("CARE mixed", said(Ready.look(folder, folder, true, true, true, List.of(), -1, T), "mic"));
    }
}
