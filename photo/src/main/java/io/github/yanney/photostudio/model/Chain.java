package io.github.yanney.photostudio.model;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/** Une queue, un cou ou un serpent : des membres accrochés les uns aux autres, qu'on tire par le bout. */
public final class Chain {
    /**
     * Un membre au moment où on l'attrape.
     * @param parent   repère de son parent, du modèle vers le monde
     * @param rotation sa rotation dans ce repère (x, y, z en radians, ordre de Minecraft)
     * @param pivot    le point autour duquel il tourne, dans le monde
     */
    public record Link(Matrix3f parent, Vector3f rotation, Vector3f pivot) {}

    /** Des noms différents pour la suite d'un même membre. */
    private static final List<Set<String>> SAME = List.of(Set.of("segment", "tail", "spine"), Set.of("neck", "head"),
            Set.of("shoulder", "arm", "forearm", "wrist", "hand"), Set.of("thigh", "leg", "shin", "calf", "ankle", "foot"));
    /** « seg » au bout de « bodyseg » : le même serpent, dont l'auteur a changé de nom en route. */
    private static final String SEGMENT = ".*seg(ment)?";
    private static final int STEPS = 80;
    /** Ce qu'un membre peut tourner en un pas, en radians, et ce que le bout peut avancer, en part de la longueur. */
    private static final float TURN = .35f, MOVE = .12f;

    private Chain() {}

    /** Ce membre, puis ceux qui le portent, du plus près au plus loin. @param keys tous les membres, écrits « corps/queue/queue2 » */
    public static List<String> line(Collection<String> keys, String key) {
        List<String> all = new ArrayList<>();
        for (String k = key; ; k = k.substring(0, k.lastIndexOf('/'))) {
            if (keys.contains(k)) all.add(k);
            if (k.indexOf('/') < 0) return all;
        }
    }

    /** Combien de membres de cette ligne font une queue ou un cou, d'après leurs noms. 1 : c'est un membre tout seul. */
    public static int usual(List<String> line) {
        int n = run(line, 0);
        // Une boule, une lame ou une flamme au bout : c'est ce qui la porte qui plie.
        return n == 1 && line.size() > 2 && run(line, 1) > 1 ? 1 + run(line, 1) : n;
    }

    private static int run(List<String> line, int from) {
        int n = 1;
        while (from + n < line.size() && follows(family(line.get(from + n)), family(line.get(from + n - 1)))) n++;
        return n;
    }

    private static boolean follows(String carrier, String name) {
        if (carrier.matches(SEGMENT) && name.matches(SEGMENT)) return true;
        // « tail_rattle » au bout de « tail ».
        return carrier.equals(name) || name.startsWith(carrier + "_") || SAME.stream().anyMatch(s -> s.contains(carrier) && s.contains(name));
    }

    /** « queue » pour « corps/queue_gauche3 ». */
    private static String family(String key) {
        String name = key.substring(key.lastIndexOf('/') + 1).toLowerCase(java.util.Locale.ROOT);
        for (String old = ""; !old.equals(name); ) {
            old = name;
            name = name.replaceFirst("(?<=.)(_?\\d+|_(left|right|rotation|squish))$", "");
        }
        return name;
    }

    /**
     * Plie toute la chaîne pour amener son bout à un endroit. Chaque membre en prend sa part : la courbe reste douce.
     * Trop loin, la chaîne se tend vers cet endroit.
     * @param links du membre qui porte les autres à celui qu'on tire
     * @param end   le point attrapé, sur le dernier membre
     * @return la nouvelle rotation de chaque membre, en radians
     */
    public static List<Vector3f> pull(List<Link> links, Vector3f end, Vector3f to) {
        int n = links.size();
        Vector3f[] at = new Vector3f[n];
        Quaternionf[] turned = new Quaternionf[n];
        for (int i = 0; i < n; i++) {
            at[i] = new Vector3f(links.get(i).pivot);
            turned[i] = new Quaternionf();
        }
        Vector3f tip = new Vector3f(end);
        float length = tip.distance(at[n - 1]);
        for (int i = 1; i < n; i++) length += at[i].distance(at[i - 1]);
        for (int step = 0; step < STEPS; step++) {
            Vector3f gap = new Vector3f(to).sub(tip);
            if (gap.length() < length * 1e-4f) break;
            if (gap.length() > length * MOVE) gap.normalize(length * MOVE);
            step(at, turned, tip, gap);
        }
        List<Vector3f> found = new ArrayList<>();
        Quaternionf carried = new Quaternionf();
        for (int i = 0; i < n; i++) {
            Link l = links.get(i);
            Matrix3f basis = Grip.unscaled(l.parent);
            // Ce que ce membre a tourné de plus que celui qui le porte, vu du repère où ses angles se comptent.
            Matrix3f own = new Matrix3f(basis).transpose().mul(new Matrix3f().rotation(new Quaternionf(carried).conjugate().mul(turned[i]))).mul(basis);
            Quaternionf now = new Quaternionf().setFromNormalized(own).mul(new Quaternionf().rotationZYX(l.rotation.z, l.rotation.y, l.rotation.x));
            found.add(Grip.angles(now, l.rotation));
            carried = turned[i];
        }
        return found;
    }

    /** La plus petite torsion de tous les membres qui fait avancer le bout d'autant. */
    private static void step(Vector3f[] at, Quaternionf[] turned, Vector3f tip, Vector3f gap) {
        int n = at.length;
        Matrix3f sum = new Matrix3f().zero();
        Vector3f[] arms = new Vector3f[n];
        for (int i = 0; i < n; i++) {
            Vector3f r = arms[i] = new Vector3f(tip).sub(at[i]);
            float far = r.length();
            if (far < 1e-5f) continue;
            // Divisé par sa distance : sinon tout se plierait à la base de la queue.
            sum.add(new Matrix3f().scaling(far).sub(new Matrix3f(new Vector3f(r).mul(r.x / far), new Vector3f(r).mul(r.y / far), new Vector3f(r).mul(r.z / far))));
        }
        float loose = (sum.m00 + sum.m11 + sum.m22) * .01f;
        sum.m00 += loose;
        sum.m11 += loose;
        sum.m22 += loose;
        Vector3f pull = sum.invert().transform(new Vector3f(gap));
        for (int i = n - 1; i >= 0; i--) {
            float far = arms[i].length();
            if (far < 1e-5f) continue;
            Vector3f axis = new Vector3f(arms[i]).div(far).cross(pull);
            float angle = axis.length();
            if (angle < 1e-7f) continue;
            Quaternionf q = new Quaternionf().rotationAxis(Math.min(angle, TURN), axis.div(angle));
            turned[i].premul(q);
            for (int k = i + 1; k < n; k++) {
                q.transform(at[k].sub(at[i])).add(at[i]);
                turned[k].premul(q);
            }
            q.transform(tip.sub(at[i])).add(at[i]);
        }
    }
}
