package io.github.yanney.brollstudio.recap;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Cherche les cris et les rires dans la piste du micro. Chacun parle à son volume et à sa hauteur : tout est comparé à la
 * voix habituelle de cet enregistrement, jamais à un niveau fixe.
 */
public final class Voice {
    /** Ce que reçoit {@link #listen} : un seul canal, des entiers de 16 bits. */
    public static final int RATE = 16000;
    private static final int HOP = RATE / 50, WINDOW = 1024;
    /** En images de 20 ms par seconde. */
    private static final int SECOND = RATE / HOP;
    /** Hauteurs de voix possibles, du plus aigu au plus grave, en échantillons par vibration. */
    private static final int HIGH = RATE / 600, LOW = RATE / 75;
    /** En dessous, en décibels, personne ne parle. */
    private static final double SILENCE = -50;
    /** Moins de voix que ça ne dit pas comment parle le joueur. */
    private static final int ENOUGH = 20 * SECOND;
    /** Deux réactions plus proches n'en font qu'une, en secondes. */
    private static final double APART = 8;

    public enum Sound { SHOUT, LAUGH }

    /** @param at secondes depuis le début ; {@code strength} : pour comparer deux réactions du même genre */
    public record Reaction(Sound sound, double at, double seconds, double strength) {}

    /** @param spoken secondes où quelqu'un parle : zéro, le micro était coupé */
    public record Heard(double spoken, List<Reaction> reactions) {}

    private float[] level = new float[SECOND * 600], pitch = new float[SECOND * 600];
    private int count;

    private Voice() {}

    public static Heard listen(InputStream in) throws IOException {
        Voice v = new Voice();
        v.measure(in);
        return v.judge();
    }

    // ---------------------------------------------------------------- mesurer

    private void measure(InputStream in) throws IOException {
        float[] window = new float[WINDOW];
        byte[] bytes = new byte[HOP * 2];
        int filled = 0;
        while (in.readNBytes(bytes, 0, bytes.length) == bytes.length) {
            System.arraycopy(window, HOP, window, 0, WINDOW - HOP);
            for (int i = 0; i < HOP; i++) window[WINDOW - HOP + i] = (short) (bytes[2 * i] & 0xFF | bytes[2 * i + 1] << 8) / 32768f;
            filled += HOP;
            if (filled >= WINDOW) add(window);
        }
    }

    private void add(float[] window) {
        if (count == level.length) {
            level = Arrays.copyOf(level, count * 2);
            pitch = Arrays.copyOf(pitch, count * 2);
        }
        double mean = 0, power = 0;
        for (float f : window) mean += f;
        mean /= WINDOW;
        float[] x = new float[WINDOW];
        for (int i = 0; i < WINDOW; i++) {
            x[i] = (float) (window[i] - mean);
            power += x[i] * x[i];
        }
        level[count] = (float) (10 * Math.log10(power / WINDOW + 1e-12));
        pitch[count] = level[count] > SILENCE ? pitch(x) : 0;
        count++;
    }

    /** La hauteur en hertz, ou 0 pour un souffle ou un bruit : une voix ressemble à elle-même une vibration plus loin. */
    private static float pitch(float[] x) {
        double[] same = new double[LOW + 1];
        double best = 0;
        for (int lag = HIGH - 1; lag <= LOW; lag++) {
            double cross = 0, a = 1e-9, b = 1e-9;
            for (int i = 0; i + lag < WINDOW; i++) {
                cross += x[i] * x[i + lag];
                a += x[i] * x[i];
                b += x[i + lag] * x[i + lag];
            }
            same[lag] = cross / Math.sqrt(a * b);
            best = Math.max(best, same[lag]);
        }
        if (best < .6) return 0;
        // La plus courte vibration qui convient : les suivantes en sont deux ou trois d'affilée.
        for (int lag = HIGH; lag < LOW; lag++) if (same[lag] >= .9 * best && same[lag] >= same[lag - 1] && same[lag] >= same[lag + 1]) return RATE / (float) lag;
        return 0;
    }

    // ---------------------------------------------------------------- juger

    private Heard judge() {
        int loud = 0, voiced = 0;
        for (int i = 0; i < count; i++) {
            if (level[i] > SILENCE) loud++;
            if (voice(i)) voiced++;
        }
        List<Reaction> all = new ArrayList<>();
        if (voiced >= ENOUGH) {
            float[] levels = new float[voiced], pitches = new float[voiced];
            for (int i = 0, n = 0; i < count; i++) if (voice(i)) {
                levels[n] = level[i];
                pitches[n++] = pitch[i];
            }
            Arrays.sort(levels);
            Arrays.sort(pitches);
            shouts(all, levels[voiced / 2], pitches[voiced / 2]);
            laughs(all, levels[voiced / 2]);
        }
        return new Heard(loud / (double) SECOND, apart(all));
    }

    /** Au-delà de 480 Hz, c'est plus souvent un sifflement qu'une voix. */
    private boolean voice(int i) {
        return pitch[i] > 0 && pitch[i] < 480;
    }

    /** Une phrase dont un morceau est à la fois plus fort et plus aigu que d'habitude : l'un sans l'autre arrive tout le temps. */
    private void shouts(List<Reaction> all, double usual, double tone) {
        for (int from = 0; from < count; from++) {
            if (level[from] <= SILENCE) continue;
            int to = from;
            for (int i = from; i < count && i - to <= SECOND * 3 / 10; i++) if (level[i] > SILENCE) to = i;
            int raised = 0, extreme = 0, first = -1;
            for (int i = from; i <= to; i++) {
                if (!voice(i) || level[i] < usual + 5 || pitch[i] < tone * 1.37) continue;
                raised++;
                if (first < 0) first = i;
                if (level[i] > usual + 10 && pitch[i] > tone * 2) extreme++;
            }
            if (raised >= SECOND * 3 / 10 || extreme >= SECOND * 12 / 100) all.add(new Reaction(Sound.SHOUT, first / (double) SECOND, (to - first + 1) / (double) SECOND, raised + 3 * extreme));
            from = to;
        }
    }

    private static final int BURSTS = SECOND * 3 / 2;

    /** Un rire : des éclats réguliers, trois à cinq par seconde, là où une phrase n'a pas de rythme. */
    private void laughs(List<Reaction> all, double usual) {
        double[] wave = new double[BURSTS];
        for (int at = 0; at + BURSTS <= count; at += SECOND / 5) {
            int loud = 0, strong = 0;
            for (int i = 0; i < BURSTS; i++) {
                if (level[at + i] > SILENCE) loud++;
                if (level[at + i] > usual - 2) strong++;
            }
            if (loud * 2 < BURSTS || strong * 10 < BURSTS) continue;
            double power = 0;
            for (int i = 0; i < BURSTS; i++) {
                double around = 0;
                for (int j = i - 12; j <= i + 12; j++) around += height(at + Math.clamp(j, 0, BURSTS - 1));
                wave[i] = height(at + i) - around / 25;
                power += wave[i] * wave[i];
            }
            if (power < 9 * BURSTS) continue;
            double best = 0;
            int beat = 0;
            for (int lag = SECOND * 18 / 100; lag <= SECOND * 3 / 10; lag++) if (same(wave, lag) > best) {
                best = same(wave, lag);
                beat = lag;
            }
            if (beat == 0) continue;
            double twice = Math.max(same(wave, 2 * beat), Math.max(same(wave, 2 * beat - 1), same(wave, 2 * beat + 1)));
            if ((best + twice) / power > 1.05) all.add(new Reaction(Sound.LAUGH, at / (double) SECOND, BURSTS / (double) SECOND, 100 * (best + twice) / power));
        }
    }

    private double height(int i) {
        return Math.max(level[i], SILENCE - 5);
    }

    private static double same(double[] wave, int lag) {
        double sum = 0;
        for (int i = 0; i + lag < wave.length; i++) sum += wave[i] * wave[i + lag];
        return sum;
    }

    /** De plusieurs réactions qui se suivent, la plus forte, au moment de la première. */
    private static List<Reaction> apart(List<Reaction> all) {
        all.sort(java.util.Comparator.comparingDouble(Reaction::at));
        List<Reaction> kept = new ArrayList<>();
        for (Reaction r : all) {
            Reaction last = kept.isEmpty() ? null : kept.getLast();
            if (last == null || r.at > last.at + last.seconds + APART) {
                kept.add(r);
                continue;
            }
            Reaction strong = r.strength > last.strength ? r : last;
            kept.set(kept.size() - 1, new Reaction(strong.sound, last.at, Math.max(last.at + last.seconds, r.at + r.seconds) - last.at, strong.strength));
        }
        return kept;
    }
}
