package io.github.yanney.brollstudio.montage;

import io.github.yanney.brollstudio.moment.Journal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MontageTest {
    /** Une minute à 60 images par seconde, dans la forme écrite par le script OBS. */
    private static final String MARKS = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE xmeml>
            <xmeml version="4"><project><name>rush</name><children><sequence id="sequence-1"><name>rush</name><duration>3600</duration><rate><timebase>60</timebase><ntsc>FALSE</ntsc></rate>\
            <media><video><format><samplecharacteristics><rate><timebase>60</timebase><ntsc>FALSE</ntsc></rate><width>1920</width><height>1080</height></samplecharacteristics></format>\
            <track><clipitem id="t0"><duration>3600</duration></clipitem></track></video><audio></audio></media><marker><name>Shiny</name></marker></sequence></children></project></xmeml>
            """;
    private static final long T = 1_766_420_000_000L;
    private static final List<Montage.Part> WHOLE = List.of(new Montage.Part(T, T + 60_000, 0, 3600));
    private static final Mp4 TEN_SECONDS = new Mp4(3840, 2160, 60, 600, false);

    private static Montage.Media plan(long from, String name) {
        return new Montage.Media(new Montage.Clip(T + from, T + from + 10_000, 0, 1, Path.of("/v/" + name + ".mp4"), name), TEN_SECONDS);
    }

    private static void has(String xml, String part) {
        assertTrue(xml != null && xml.contains(part), () -> part + "\nabsent de\n" + xml);
    }

    @Test
    void aPlanStartsWhereItHappened() {
        String xml = Montage.build(MARKS, WHOLE, List.of(plan(20_000, "Évoli & co")));
        has(xml, "</clipitem></track><track><clipitem id=\"plan-1\">");
        has(xml, "<name>Évoli &amp; co</name><enabled>TRUE</enabled><duration>600</duration><rate><timebase>60</timebase><ntsc>FALSE</ntsc></rate><start>1200</start><end>1800</end><in>0</in><out>600</out>");
        has(xml, "<pathurl>file://localhost/v/%c3%89voli%20%26%20co.mp4</pathurl>");
        has(xml, "<value>50.0</value>");
        has(xml, "<marker><name>Shiny</name></marker>");
    }

    @Test
    void theProjectPanelHasAFolderForEachKind() {
        String file = "<file id=\"file-1\"><name>rush.mp4</name><media><video></video><audio><channelcount>2</channelcount></audio></media></file>";
        String xml = Montage.build(MARKS.replace("<duration>3600</duration></clipitem>", "<duration>3600</duration>" + file + "</clipitem>"), WHOLE, List.of(plan(20_000, "a"), plan(40_000, "b"), plan(50_000, "a")));
        has(xml, "<children><bin><name>Rushs</name><children><clip id=\"master-1\"");
        has(xml, "<bin><name>Plans</name><children><clip id=\"plan-master-1\"");
        has(xml, "<trackindex>2</trackindex></sourcetrack></clipitem></track></audio></media></clip></children></bin>");
        has(xml, "</children></bin><sequence id=\"sequence-1\">");
        // Décrit une seule fois, avant la séquence : sinon Premiere l'importe en double.
        assertEquals(2, xml.split(java.util.regex.Pattern.quote(file), -1).length);
        assertEquals(3, xml.split("<pathurl>", -1).length);
        has(xml, "<clipitem id=\"t0\"><duration>3600</duration><file id=\"file-1\"/></clipitem>");
    }

    @Test
    void plansOfTheSameMomentGoOnTopOfEachOther() {
        String xml = Montage.build(MARKS, WHOLE, List.of(plan(30_000, "c"), plan(20_000, "a"), plan(21_000, "b")));
        has(xml, "plan-2");
        // Le troisième tient derrière le premier.
        assertTrue(xml.indexOf(">c<") < xml.indexOf(">b<"), xml);
        assertEquals(3, xml.substring(xml.indexOf("<sequence")).split("<track>").length - 1);
    }

    @Test
    void onlyWhatTheVideoSawIsKept() {
        // Commencé 4 s avant la vidéo : on en voit les 6 dernières secondes.
        has(Montage.build(MARKS, WHOLE, List.of(plan(-4_000, "a"))), "<start>0</start><end>360</end><in>240</in><out>600</out>");
        // La suite du plan reste dans son fichier : il suffit d'étirer son bord dans Premiere.
        has(Montage.build(MARKS, WHOLE, List.of(plan(55_000, "a"))), "<duration>600</duration><rate><timebase>60</timebase><ntsc>FALSE</ntsc></rate><start>3300</start><end>3600</end><in>0</in><out>300</out>");
        assertNull(Montage.build(MARKS, WHOLE, List.of(plan(90_000, "a"))));
        assertNull(Montage.build(MARKS, WHOLE, List.of(plan(59_500, "a"))), "une demi-seconde");
    }

    @Test
    void aPauseShiftsWhatFollows() {
        // 20 s de vidéo, une minute de pause, puis 40 s.
        List<Montage.Part> parts = List.of(new Montage.Part(T, T + 20_000, 0, 1200), new Montage.Part(T + 80_000, T + 120_000, 1200, 3600));
        has(Montage.build(MARKS, parts, List.of(plan(90_000, "a"))), "<start>1800</start>");
        has(Montage.build(MARKS, parts, List.of(plan(77_000, "a"))), "<start>1200</start><end>1620</end><in>180</in>");
    }

    @Test
    void aPlanAcrossAPauseIsCutInTwo() {
        // OBS en pause de 20 s à 23 s, pendant le plan.
        List<Montage.Part> parts = List.of(new Montage.Part(T, T + 20_000, 0, 1200), new Montage.Part(T + 23_000, T + 63_000, 1200, 3600));
        String xml = Montage.build(MARKS, parts, List.of(plan(15_000, "a")));
        has(xml, "<start>900</start><end>1200</end><in>0</in><out>300</out>");
        has(xml, "<start>1200</start><end>1320</end><in>480</in><out>600</out><file id=\"plan-file-1\"/>");
        assertEquals(2, xml.substring(xml.indexOf("<sequence")).split("<track>").length - 1, "les deux morceaux se suivent sur la même piste");
        // Le jeu en pause de 25 s à 40 s : le replay, lui, continue.
        Path file = Path.of("/v/a.mp4");
        xml = Montage.build(MARKS, WHOLE, List.of(new Montage.Media(new Montage.Clip(T + 20_000, T + 25_000, 0, .5, file, "a"), TEN_SECONDS),
                new Montage.Media(new Montage.Clip(T + 40_000, T + 45_000, .5, 1, file, "a"), TEN_SECONDS)));
        has(xml, "<start>1200</start><end>1500</end><in>0</in><out>300</out>");
        has(xml, "<start>2400</start><end>2700</end><in>300</in><out>600</out><file id=\"plan-file-1\"/>");
    }

    @Test
    void aTimelapseStartsWithItsAction() {
        // Une minute de jeu en 6 s de vidéo.
        Montage.Media fast = new Montage.Media(new Montage.Clip(T, T + 60_000, 0, 1, Path.of("/v/a.mp4"), "a"), new Mp4(3840, 2160, 60, 360, false));
        has(Montage.build(MARKS, WHOLE, List.of(fast)), "<start>0</start><end>360</end><in>0</in><out>360</out>");
    }

    @Test
    void theRushKeepsItsOwnRate() {
        String film = MARKS.replace("<timebase>60</timebase><ntsc>FALSE</ntsc>", "<timebase>30</timebase><ntsc>TRUE</ntsc>").replace("3600", "1798");
        String xml = Montage.build(film, List.of(new Montage.Part(T, T + 60_000, 0, 1798)), List.of(plan(20_000, "a")));
        has(xml, "<duration>300</duration><rate><timebase>30</timebase><ntsc>TRUE</ntsc></rate><start>599</start><end>899</end><in>0</in><out>300</out>");
        has(xml, "<rate><timebase>60</timebase><ntsc>FALSE</ntsc></rate><duration>600</duration>");
    }

    private static byte[] box(String name, byte[]... content) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] c : content) out.writeBytes(c);
        return ByteBuffer.allocate(8 + out.size()).putInt(8 + out.size()).put(name.getBytes(StandardCharsets.US_ASCII)).put(out.toByteArray()).array();
    }

    private static byte[] ints(int... values) {
        ByteBuffer b = ByteBuffer.allocate(4 * values.length);
        for (int v : values) b.putInt(v);
        return b.array();
    }

    private static byte[] track(String kind, int scale, int duration, int frames) {
        return box("trak", box("tkhd", ints(0, 0, 0, 1, 0, duration, 3840 << 16, 2160 << 16)), box("mdia", box("mdhd", ints(0, 0, 0, scale, duration, 0)),
                box("hdlr", ints(0, 0), kind.getBytes(StandardCharsets.US_ASCII), ints(0, 0, 0)), box("minf", box("stbl", box("stsz", ints(0, 0, frames))))));
    }

    private static byte[] video(int frames) {
        // Une boîte de plus de 4 Go annonce sa taille autrement.
        byte[] large = ByteBuffer.allocate(24).putInt(1).put("mdat".getBytes(StandardCharsets.US_ASCII)).putLong(24).array();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] b : new byte[][] {box("ftyp", ints(0)), large, box("moov", box("mvhd", ints(0)), track("soun", 48000, 480000, 469), track("vide", 15360, frames * 256, frames))}) out.writeBytes(b);
        return out.toByteArray();
    }

    @Test
    void theHeaderOfAVideoIsRead(@TempDir Path folder) throws IOException {
        Path file = Files.write(folder.resolve("a.mp4"), video(600));
        assertEquals(new Mp4(3840, 2160, 60, 600, true), Mp4.read(file));
        Files.write(file, new byte[] {0, 0, 0, 8, 'f', 't', 'y', 'p', 0, 0, 0, 0, 'm', 'd', 'a', 't'});
        assertThrows(IOException.class, () -> Mp4.read(file));
    }

    @Test
    void theFileFollowsWhateverComesLast(@TempDir Path folder) throws IOException {
        Premiere premiere = new Premiere(folder.resolve("commun"), () -> {});
        Path plan = Files.write(folder.resolve("01 Shiny.mp4"), video(600)), marks = folder.resolve("rush d'été - repères.xml"), montage = folder.resolve("rush d'été - montage.xml");
        List<Journal.Span> at20 = List.of(new Journal.Span(400, 500, T + 20_000), new Journal.Span(500, 600, T + 25_000));
        premiere.add(plan, "Shiny\tÉvoli", at20);
        premiere.add(plan, "Partie sans heure", List.of());
        assertFalse(premiere.build());
        // OBS s'arrête après l'export.
        Files.writeString(marks, MARKS);
        Files.writeString(folder.resolve("commun/rushs.txt"), "une ligne abîmée\n" + T + "\t" + (T + 60_000) + "\t0\t3600\t" + marks + "\n");
        assertTrue(premiere.build());
        has(Files.readString(montage), "<name>Shiny Évoli</name>");
        has(Files.readString(montage), "<start>1500</start><end>1800</end><in>300</in><out>600</out>");
        assertFalse(premiere.build(), "rien n'a changé");
        // Le même plan exporté à nouveau remplace le premier, et une vidéo abîmée n'empêche pas les autres.
        premiere.add(Files.write(folder.resolve("02 Shiny.mp4"), video(600)), "Shiny Évoli", at20);
        premiere.add(Files.write(folder.resolve("coupé.mp4"), new byte[20]), "Coupé", at20);
        assertTrue(premiere.build());
        String xml = Files.readString(montage);
        has(xml, "02 Shiny.mp4");
        assertFalse(xml.contains("01 Shiny.mp4") || xml.contains("Coupé"), xml);
        assertEquals(List.of(montage), premiere.made());
    }
}
