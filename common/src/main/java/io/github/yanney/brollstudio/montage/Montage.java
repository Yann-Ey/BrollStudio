package io.github.yanney.brollstudio.montage;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Le fichier de repères du script OBS, avec en plus les plans du replay posés au-dessus du rush, à l'heure où ils se sont
 * passés. Le rush reste entier : rien n'est choisi ni coupé à la place du monteur.
 */
final class Montage {
    /** Un morceau du rush sans pause : ses heures réelles en millisecondes, et ses images dans la vidéo. */
    record Part(long from, long to, int first, int last) {
        double frame(long time) {
            return first + (double) (time - from) * (last - first) / (to - from);
        }

        /** Moins d'une seconde en commun ne se verrait que comme un défaut. */
        boolean saw(Clip c) {
            return Math.min(to, c.to) - Math.max(from, c.from) >= 1000;
        }
    }

    /** Un passage d'un plan exporté : l'heure réelle de ce qu'on y voit, et où il commence et finit dans sa vidéo, de 0 à 1. */
    record Clip(long from, long to, double first, double last, Path file, String name) {
        double at(long time) {
            return first + (last - first) * (time - from) / (to - from);
        }
    }

    record Media(Clip clip, Mp4 video) {}

    /** Un morceau de plan posé : ses images dans le montage, puis dans la vidéo du plan qui en compte {@code whole}. */
    private record Piece(Media media, int start, int stop, int in, int whole) {}

    private static final String TRACKS = "</track></video>";
    private static final Pattern SEQUENCE = Pattern.compile("(<sequence [^>]*><name>[^<]*</name>)<duration>(\\d+)</duration>(<rate><timebase>(\\d+)</timebase><ntsc>(\\w+)</ntsc></rate>)"),
            HEIGHT = Pattern.compile("<format><samplecharacteristics>.*?<height>(\\d+)</height>");

    /**
     * @param marks le contenu de « … - repères.xml »
     * @param parts les morceaux de ce rush
     * @return {@code null} si aucun plan ne s'est passé pendant ce rush
     */
    static String build(String marks, List<Part> parts, List<Media> plans) {
        Matcher sequence = SEQUENCE.matcher(marks), format = HEIGHT.matcher(marks);
        int end = marks.indexOf(TRACKS);
        if (!sequence.find() || !format.find() || end < 0) return null;
        double fps = Integer.parseInt(sequence.group(4)) / (sequence.group(5).equals("TRUE") ? 1.001 : 1);
        int height = Integer.parseInt(format.group(1)), length = Integer.parseInt(sequence.group(2)), count = 0;
        List<Piece> pieces = new ArrayList<>();
        for (Media m : plans) {
            Clip c = m.clip;
            int whole = (int) Math.round(m.video.seconds() * fps);
            for (Part p : parts) {
                if (!p.saw(c)) continue;
                long from = Math.max(c.from, p.from), to = Math.min(c.to, p.to);
                int in = (int) Math.round(whole * c.at(from)), start = (int) Math.round(p.frame(from)), stop = start + (int) Math.round(whole * c.at(to)) - in;
                if (stop > start) pieces.add(new Piece(m, start, stop, in, whole));
            }
        }
        if (pieces.isEmpty()) return null;
        // Deux plans du même moment : chacun sa piste.
        List<List<Piece>> tracks = new ArrayList<>();
        pieces.sort(Comparator.comparingInt(Piece::start));
        for (Piece p : pieces) {
            List<Piece> free = tracks.stream().filter(t -> t.getLast().stop <= p.start).findFirst().orElse(null);
            if (free == null) tracks.add(free = new ArrayList<>());
            free.add(p);
            length = Math.max(length, p.stop);
        }
        StringBuilder added = new StringBuilder();
        List<Path> files = new ArrayList<>();
        for (List<Piece> track : tracks) {
            added.append("<track>");
            for (Piece p : track) added.append(item(++count, p, sequence.group(3), files, 100.0 * height / p.media.video.height()));
            added.append("</track>");
        }
        StringBuilder out = new StringBuilder(marks).insert(end + "</track>".length(), added);
        return out.replace(sequence.start(), sequence.end(), sequence.group(1) + "<duration>" + length + "</duration>" + sequence.group(3)).toString();
    }

    /** @param files les vidéos déjà décrites plus haut : une seule fois chacune, sinon Premiere les importe en double */
    private static String item(int n, Piece p, String rate, List<Path> files, double scale) {
        Mp4 v = p.media.video;
        Clip c = p.media.clip;
        boolean known = files.contains(c.file);
        if (!known) files.add(c.file);
        int id = files.indexOf(c.file) + 1;
        String file = "<file id=\"plan-file-" + id + "\"/>";
        if (!known) {
            long base = Math.round(v.fps());
            String own = tag("rate", tag("timebase", base), tag("ntsc", base - v.fps() > .01 ? "TRUE" : "FALSE"));
            String image = tag("video", tag("samplecharacteristics", own, tag("width", v.width()), tag("height", v.height()), tag("pixelaspectratio", "square"), tag("fielddominance", "none")));
            String sound = tag("audio", tag("samplecharacteristics", tag("depth", 16), tag("samplerate", 48000)), tag("channelcount", 2));
            file = tag("file id=\"plan-file-" + id + "\"", tag("name", escape(c.file.getFileName().toString())), tag("pathurl", url(c.file)), own, tag("duration", v.frames()),
                    tag("media", image, v.sound() ? sound : ""));
        }
        // Un plan en 4K dans un montage en 1080p : sans cette échelle, on n'en verrait que le centre.
        String size = tag("filter", tag("effect", tag("name", "Basic Motion"), tag("effectid", "basic"), tag("effectcategory", "motion"), tag("effecttype", "motion"), tag("mediatype", "video"),
                tag("parameter", tag("parameterid", "scale"), tag("name", "Scale"), tag("valuemin", 0), tag("valuemax", 1000), tag("value", scale))));
        return tag("clipitem id=\"plan-" + n + "\"", tag("masterclipid", "plan-master-" + id), tag("name", escape(c.name)), tag("enabled", "TRUE"), tag("duration", p.whole), rate,
                tag("start", p.start), tag("end", p.stop), tag("in", p.in), tag("out", p.in + p.stop - p.start), file, size);
    }

    private static String tag(String name, Object... content) {
        StringBuilder out = new StringBuilder("<").append(name).append('>');
        for (Object c : content) out.append(c);
        return out.append("</").append(name.split(" ")[0]).append('>').toString();
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** Écrit comme le script OBS, dans la forme que Premiere relit. */
    static String url(Path file) {
        String path = file.toString().replace('\\', '/');
        StringBuilder out = new StringBuilder("file://localhost").append(path.startsWith("/") ? "" : "/");
        for (byte b : path.getBytes(StandardCharsets.UTF_8)) {
            boolean plain = b >= '0' && b <= '9' || b >= 'A' && b <= 'Z' || b >= 'a' && b <= 'z' || "-._~/".indexOf(b) >= 0;
            out.append(plain ? String.valueOf((char) b) : "%%%02x".formatted(b));
        }
        return out.toString();
    }
}
