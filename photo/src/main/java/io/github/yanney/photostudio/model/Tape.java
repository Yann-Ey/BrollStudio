package io.github.yanney.photostudio.model;

import com.google.gson.JsonObject;
import io.github.yanney.photostudio.math.Ease;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * La place de chacun à un instant d'une partie filmée, lue dans le fichier de Flashback. Il la note à chaque tick, mais ne la rend pas
 * toujours à l'écran : après un saut, un Pokémon peut rester là où il est apparu, et sa tête ne suit jamais.
 */
public final class Tape {
    /**
     * @param yaw    là où il va
     * @param head   là où il regarde
     * @param stride l'ampleur de ses pas, de 0 à 1, comptée comme dans le jeu
     */
    public record Place(double x, double y, double z, float yaw, float pitch, float head, float stride) {
        /** En degrés. Plus loin que ça, la tête n'est pas seulement tournée vers quelqu'un : une créature arrêtée finit de face. */
        private static final float TWIST = 30;

        /** Le côté où est tourné le corps d'une créature. Le fichier ne le garde pas. */
        public float body() {
            return Math.abs(Ease.wrap(head - yaw)) > TWIST ? head : yaw;
        }
    }

    /** Ce que le jeu garde de l'ampleur des pas d'un tick au suivant. */
    private static final float FADE = .6f;
    private static final int MAGIC = 0xD780E884;

    private final Map<Integer, Place> places = new HashMap<>();
    /** Le dernier tick où chacun a bougé. */
    private final Map<Integer, Integer> moved = new HashMap<>();
    private final int end;
    private int now;

    private Tape(int end) {
        this.end = end;
    }

    /** @return la place de chacun à cet instant, par numéro ; vide si le fichier est illisible */
    public static Map<Integer, Place> places(Path replay, int tick) {
        Tape tape = new Tape(tick);
        try (ZipFile zip = new ZipFile(replay.toFile())) {
            int start = 0;
            for (var part : Reel.object(Reel.meta(replay), "chunks").entrySet()) {
                ZipEntry entry = zip.getEntry(part.getKey());
                if (start >= tick || entry == null || !(part.getValue() instanceof JsonObject about)) break;
                tape.now = start;
                try (DataInputStream in = new DataInputStream(new BufferedInputStream(zip.getInputStream(entry), 1 << 16))) {
                    tape.read(in);
                }
                start += Reel.number(about, "duration", 0);
            }
        } catch (IOException | RuntimeException e) {
            System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Places illisibles : " + replay, e);
            return Map.of();
        }
        tape.places.replaceAll((id, p) -> new Place(p.x, p.y, p.z, p.yaw, p.pitch, p.head, tape.faded(id, p.stride, tick)));
        return tape.places;
    }

    /** Une suite d'actions, chacune avec sa taille : celles qui ne déplacent personne sont sautées. */
    private void read(DataInputStream in) throws IOException {
        if (in.readInt() != MAGIC) throw new IOException("Ce n'est pas un morceau de replay");
        List<String> names = new ArrayList<>();
        for (int i = number(in); i > 0; i--) names.add(text(in));
        in.skipNBytes(in.readInt());
        while (now < end) {
            int next = in.read();
            if (next < 0) return;
            String name = names.get(number(in, next));
            int size = in.readInt();
            if (name.endsWith(":action/move_entities")) move(new DataInputStream(new ByteArrayInputStream(in.readNBytes(size))));
            else in.skipNBytes(size);
            if (name.endsWith(":action/next_tick")) now++;
        }
    }

    private void move(DataInputStream in) throws IOException {
        for (int worlds = number(in); worlds > 0; worlds--) {
            text(in);
            for (int i = number(in); i > 0; i--) {
                int id = number(in);
                double x = in.readDouble(), y = in.readDouble(), z = in.readDouble();
                float yaw = in.readFloat(), pitch = in.readFloat(), head = in.readFloat(), stride = 0;
                // S'il touche le sol.
                in.readBoolean();
                Place before = places.get(id);
                if (before != null) {
                    stride = faded(id, before.stride, now);
                    stride += (float) (Math.min(Math.hypot(x - before.x, z - before.z) * 4, 1) - stride) * (1 - FADE);
                }
                places.put(id, new Place(x, y, z, yaw, pitch, head, stride));
                moved.put(id, now);
            }
        }
    }

    /** L'ampleur de ses pas retombe à chaque tick où il n'a pas bougé. */
    private float faded(int id, float stride, int tick) {
        return stride * (float) Math.pow(FADE, Math.max(0, tick - moved.get(id) - 1));
    }

    private static int number(DataInputStream in) throws IOException {
        return number(in, in.readUnsignedByte());
    }

    /** Un nombre écrit par paquets de sept bits, comme partout dans Minecraft. */
    private static int number(DataInputStream in, int first) throws IOException {
        int all = first & 127;
        for (int shift = 7; (first & 128) != 0; shift += 7) {
            first = in.readUnsignedByte();
            all |= (first & 127) << shift;
        }
        return all;
    }

    private static String text(DataInputStream in) throws IOException {
        return new String(in.readNBytes(number(in)), StandardCharsets.UTF_8);
    }
}
