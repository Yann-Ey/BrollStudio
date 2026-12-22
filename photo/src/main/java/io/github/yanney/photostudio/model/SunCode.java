package io.github.yanney.photostudio.model;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Beaucoup de shaders, dont Complementary et BSL, recalculent eux-mêmes la direction du soleil à partir de l'heure.
 * Ce calcul a toujours la même forme : on y ajoute la rotation choisie dans le studio.
 */
public final class SunCode {
    /** Cosinus et sinus de l'angle. */
    public static final String TURN = "photostudioSun";
    private static final String MATRIX = "(mat3(" + TURN + ".x, 0.0, -" + TURN + ".y, 0.0, 1.0, 0.0, " + TURN + ".y, 0.0, " + TURN + ".x) * ";
    private static final Pattern SUN = Pattern.compile("vec3\\s*\\(\\s*-\\s*sin\\s*\\(\\s*(\\w+)\\s*\\)\\s*,\\s*cos\\s*\\(\\s*\\1\\s*\\)\\s*\\*");
    private static final Pattern HEADER = Pattern.compile("(?m)^\\s*#\\s*(version|extension)\\b.*$");

    private SunCode() {}

    /** @return le même texte si ce programme ne calcule pas la direction du soleil */
    public static String turn(String source) {
        Matcher m = SUN.matcher(source);
        StringBuilder out = new StringBuilder();
        int from = 0;
        while (m.find(from)) {
            int end = close(source, source.indexOf('(', m.start()));
            if (end < 0) break;
            out.append(source, from, m.start()).append(MATRIX).append(source, m.start(), end).append(')');
            from = end;
        }
        if (from == 0) return source;
        out.append(source.substring(from));
        Matcher header = HEADER.matcher(out);
        int at = 0;
        while (header.find()) at = header.end();
        return out.insert(at, "\nuniform vec2 " + TURN + ";\n").toString();
    }

    /** @return juste après la parenthèse qui ferme celle-ci, ou -1 */
    private static int close(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            if (s.charAt(i) == '(') depth++;
            else if (s.charAt(i) == ')' && --depth == 0) return i + 1;
        }
        return -1;
    }
}
