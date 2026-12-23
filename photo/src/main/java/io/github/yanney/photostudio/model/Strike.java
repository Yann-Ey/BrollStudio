package io.github.yanney.photostudio.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Le déroulé d'une attaque de Cobblemon : qui joue quelle animation, et quelles particules partent d'où, à quel moment.
 * On la suppose réussie : le lanceur est au sol, la cible est touchée et ne tombe pas K.O.
 */
public final class Strike {
    /** @param names de la plus précise à la plus générale : un Pokémon joue la première qu'il connaît */
    public record Move(float at, boolean onTarget, List<String> names) {}

    /**
     * @param onTarget les particules partent de la cible, sinon du lanceur
     * @param from les accroches d'où elles partent, de la préférée à la moins bonne
     * @param to celles visées en face, vide si l'effet ne vise personne
     * @param lasts après tant de secondes, plus aucune particule ne naît. 0 : l'effet s'arrête tout seul
     */
    public record Burst(float at, boolean onTarget, String effect, List<String> from, List<String> to, float lasts) {
        Burst(float at, boolean onTarget, String effect, List<String> from, List<String> to) {
            this(at, onTarget, effect, from, to, 0);
        }
    }

    /** Les attaques à plusieurs coups en donnent de 2 à 5 : on montre la plus complète. */
    private static final int HITS = 5;
    private static final Pattern PARTICLE = Pattern.compile("q(?:uery)?\\.particle\\(\\s*'([^']+)'\\s*(?:,\\s*'([^']+)')?");
    private static final Pattern TEST = Pattern.compile("(.+?)\\s*(==|!=|>=|<=|>|<)\\s*(.+)");

    public final List<Move> moves = new ArrayList<>();
    public final List<Burst> bursts = new ArrayList<>();
    /** En secondes, du début jusqu'à la fin des dernières particules. */
    public float length;

    private final Map<String, String> words;

    private Strike(Map<String, String> words) {
        this.words = words;
    }

    /** @param words ce que valent {@code q.move.name}, {@code q.move.type} et {@code q.move.damage_category} */
    public static Strike read(JsonObject json, Map<String, String> words) {
        Strike s = new Strike(words);
        if (json.get("timeline") instanceof JsonArray all) s.length = s.play(all, 0);
        for (Move m : s.moves) s.length = Math.max(s.length, m.at);
        for (Burst b : s.bursts) s.length = Math.max(s.length, b.at);
        return s;
    }

    /** Un effet posé sur quelqu'un : des particules, et rien d'autre. */
    static Strike of(List<Burst> bursts) {
        Strike s = new Strike(Map.of());
        s.bursts.addAll(bursts);
        for (Burst b : bursts) s.length = Math.max(s.length, b.at + Math.max(b.lasts, 1));
        return s;
    }

    /** Vrai si l'attaque fait quelque chose chez la cible, ou la vise. */
    public boolean aims() {
        return bursts.stream().anyMatch(b -> b.onTarget || !b.to.isEmpty());
    }

    /** L'animation jouée à cet instant par le lanceur ou par la cible, ou {@code null} si elle n'a pas encore commencé. */
    public Move playing(float at, boolean onTarget) {
        Move now = null;
        for (Move m : moves) if (m.onTarget == onTarget && m.at <= at && (now == null || m.at >= now.at)) now = m;
        return now;
    }

    /** @return l'heure à laquelle finit cette suite d'étapes */
    private float play(JsonArray steps, float at) {
        for (JsonElement e : steps) if (e instanceof JsonObject step) at = play(step, at);
        return at;
    }

    private float play(JsonObject step, float at) {
        String type = text(step, "type");
        if (type.startsWith("cobblemon:")) type = type.substring(10);
        if (step.has("condition") && !holds(text(step, "condition"), null)) return at;
        switch (type) {
            case "pause" -> {
                return at + number(step, "pause");
            }
            case "sequence" -> {
                return step.get("keyframes") instanceof JsonArray a ? play(a, at) : at;
            }
            case "parallel" -> {
                float end = at;
                if (step.get("keyframes") instanceof JsonArray a) for (JsonElement e : a) if (e instanceof JsonObject o) end = Math.max(end, play(o, at));
                return end;
            }
            case "fork" -> {
                // Une branche à part : la suite ne l'attend pas.
                if (step.get("keyframes") instanceof JsonArray a) length = Math.max(length, play(a, at));
                return at;
            }
            case "animation" -> {
                List<String> names = list(step, "animation", "physical").stream().map(this::spell).toList();
                for (boolean target : SIDES) if (concerns(step, target)) moves.add(new Move(at, target, names));
                return at + number(step, "delay");
            }
            case "entity_particles" -> {
                String effect = spell(text(step, "effect"));
                // Cobblemon ne lit pas « locator » au singulier, qu'on trouve dans certaines attaques : l'effet part alors de « target ».
                List<String> from = list(step, "locators", "target"), to = step.has("targetLocators") ? list(step, "targetLocators", "target") : List.of();
                if (!effect.isEmpty()) for (boolean target : SIDES) if (concerns(step, target)) bursts.add(new Burst(at, target, effect, from, to));
                return at + number(step, "delay");
            }
            case "entity_molang" -> {
                for (String line : list(step, "expressions", "")) {
                    Matcher m = PARTICLE.matcher(line);
                    while (m.find()) for (boolean target : SIDES) if (concerns(step, target)) bursts.add(new Burst(at, target, m.group(1), List.of(m.group(2) == null ? "root" : m.group(2)), List.of()));
                }
                return at;
            }
            default -> {
                return at;
            }
        }
    }

    private static final boolean[] SIDES = {false, true};

    /** Sans condition, une étape ne concerne que le lanceur. */
    private boolean concerns(JsonObject step, boolean target) {
        String condition = text(step, "entityCondition");
        return condition.isEmpty() ? !target : holds(condition, target);
    }

    /** Ce que l'on ne sait pas juger est tenu pour vrai : mieux vaut un effet de trop qu'une attaque vide. */
    boolean holds(String condition, Boolean target) {
        for (String choice : condition.split("\\|\\|")) {
            boolean all = true;
            for (String part : choice.split("&&")) all &= one(part.trim(), target);
            if (all) return true;
        }
        return false;
    }

    private boolean one(String part, Boolean target) {
        while (part.startsWith("(") && part.endsWith(")") && part.indexOf(')') == part.length() - 1) part = part.substring(1, part.length() - 1).trim();
        Matcher m = TEST.matcher(part);
        if (!m.matches()) {
            boolean not = part.startsWith("!");
            Object v = value(not ? part.substring(1).trim() : part, target);
            return v == null || not != truth(v);
        }
        Object a = value(m.group(1).trim(), target), b = value(m.group(3).trim(), target);
        if (a == null || b == null) return true;
        if (a instanceof String || b instanceof String) return m.group(2).equals("!=") != a.equals(b);
        double x = figure(a), y = figure(b);
        return switch (m.group(2)) {
            case "==" -> x == y;
            case "!=" -> x != y;
            case ">=" -> x >= y;
            case "<=" -> x <= y;
            case ">" -> x > y;
            default -> x < y;
        };
    }

    private static boolean truth(Object v) {
        return v instanceof Boolean b ? b : v instanceof Double d ? d != 0 : !v.toString().isEmpty();
    }

    private static double figure(Object v) {
        return v instanceof Double d ? d : truth(v) ? 1 : 0;
    }

    /** @return un vrai ou faux, un nombre, un mot, ou {@code null} pour ce qu'on ne connaît pas */
    private Object value(String s, Boolean target) {
        if (s.equals("true") || s.equals("false")) return s.equals("true");
        if (s.length() > 1 && s.startsWith("'") && s.endsWith("'")) return s.substring(1, s.length() - 1);
        if (s.matches("-?\\d+(\\.\\d+)?")) return Double.parseDouble(s);
        String name = s.replaceFirst("\\(.*", "").replaceFirst("^query\\.", "q.");
        return switch (name) {
            case "q.entity.is_user" -> target == null ? null : !target;
            case "q.missed", "q.failed", "q.target_fainted" -> false;
            case "q.hurt" -> target == null || target;
            case "q.entity.is_on_ground", "q.do_effect_walks" -> true;
            case "q.hit_count" -> (double) HITS;
            default -> words.get(name);
        };
    }

    /** {@code 'cobblemon:impact_' + q.move.type} donne {@code cobblemon:impact_fire} ; un nom tout simple reste tel quel. */
    private String spell(String text) {
        if (!text.contains("'") && !text.startsWith("q.")) return text;
        StringBuilder out = new StringBuilder();
        for (String part : text.split("\\+")) {
            String p = part.trim();
            Object v = p.startsWith("'") && p.endsWith("'") && p.length() > 1 ? p.substring(1, p.length() - 1) : words.get(p);
            if (v == null) return "";
            out.append(v);
        }
        return out.toString();
    }

    private static String text(JsonObject o, String key) {
        return o.get(key) instanceof JsonElement e && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    private static float number(JsonObject o, String key) {
        try {
            return Math.max(0, Float.parseFloat(text(o, key)));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Une liste, ou un seul nom. */
    private static List<String> list(JsonObject o, String key, String otherwise) {
        List<String> all = new ArrayList<>();
        if (o.get(key) instanceof JsonArray a) for (JsonElement e : a) if (e.isJsonPrimitive()) all.add(e.getAsString());
        if (!text(o, key).isEmpty()) all.add(text(o, key));
        return all.isEmpty() && !otherwise.isEmpty() ? List.of(otherwise) : all;
    }
}
