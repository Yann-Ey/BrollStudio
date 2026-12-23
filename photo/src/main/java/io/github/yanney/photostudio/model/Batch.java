package io.github.yanney.photostudio.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Les variantes d'une même photo : chaque vue gardée, à chaque heure, avec chaque angle et chaque lumière demandés.
 * @param name    ce qui distingue ses fichiers, sans parler de la lumière
 * @param light   le côté d'où vient la lumière, ou {@code null} pour celle de la scène
 * @param lights  vrai si la même photo est prise avec d'autres lumières
 * @param version -1 : celle qu'on est en train de régler
 */
public record Batch(PhotoScene.Shot camera, int hour, String name, Sunlight.Side light, boolean lights, int version) {
    public static final int MOST = 60;

    /** Une photo toute seule, comme on la voit. */
    public Batch(PhotoScene.Shot camera, int hour) {
        this(camera, hour, "", null, false, -1);
    }

    /** La même pour une version de la scène. */
    Batch of(int version, String label) {
        return new Batch(camera, hour, "_version-" + label + name, light, lights, version);
    }

    /** Ce qui distingue ses fichiers de ceux des autres variantes. */
    public String suffix() {
        return lights ? name + "_lumiere-" + light.file : name;
    }

    /**
     * @param views  faux : seulement la vue actuelle
     * @param hours  heures du monde, vide pour garder celle de la scène
     * @param fovs   angles de vue, vide pour garder celui de chaque vue
     * @param lights côtés d'où faire venir la lumière, vide pour garder celle de la scène
     */
    public static List<Batch> all(PhotoScene scene, boolean views, List<Integer> hours, List<Integer> fovs, Set<Sunlight.Side> lights) {
        // Celle de devant en premier : elle montre les visages, les autres s'ajoutent par-dessus.
        List<Sunlight.Side> sides = new ArrayList<>(List.of(Sunlight.Side.values()).reversed());
        sides.retainAll(lights);
        if (sides.isEmpty()) sides.add(null);
        List<Batch> all = new ArrayList<>();
        List<PhotoScene.Shot> shots = views && !scene.shots.isEmpty() ? scene.shots : List.of(scene.camera);
        for (int i = 0; i < shots.size(); i++) {
            PhotoScene.Shot s = shots.get(i);
            String view = shots.size() == 1 ? "" : "_vue-" + (i + 1) + (s.name.isBlank() ? "" : "-" + Shoot.slug(s.name));
            for (int h : hours.isEmpty() ? List.of(scene.hour) : hours) {
                String time = hours.size() < 2 ? "" : "_" + String.format("%02dh%02d", (h / 1000 + 6) % 24, h % 1000 * 60 / 1000);
                for (int v : fovs.isEmpty() ? List.of(-1) : fovs) {
                    PhotoScene.Shot c = s.copy();
                    if (v > 0) c.fov = v;
                    String name = view + time + (fovs.size() < 2 ? "" : "_fov" + v);
                    for (Sunlight.Side side : sides) if (all.size() < MOST) all.add(new Batch(c, h, name, side, sides.size() > 1, -1));
                }
            }
        }
        return all;
    }

    /** « 6000, 13000 » ; ce qui n'est pas un nombre dans les bornes est ignoré. */
    public static List<Integer> numbers(String text, int min, int max) {
        List<Integer> all = new ArrayList<>();
        for (String s : text.split("[^0-9]+")) {
            if (s.isEmpty() || s.length() > 6) continue;
            int n = Integer.parseInt(s);
            if (n >= min && n <= max && !all.contains(n) && all.size() < 12) all.add(n);
        }
        return all;
    }

    /** « 7 12 18 » ou « 18h30 » : heures de la journée, rendues en temps du jeu, où 0 est 6 h du matin. */
    public static List<Integer> hours(String text) {
        List<Integer> all = new ArrayList<>();
        for (String s : text.toLowerCase(java.util.Locale.ROOT).split("[^0-9h:]+")) {
            String[] p = s.split("[h:]", -1);
            if (p[0].isEmpty() || p[0].length() > 2 || p.length > 1 && p[1].length() > 2) continue;
            int h = Integer.parseInt(p[0]), m = p.length > 1 && !p[1].isEmpty() ? Integer.parseInt(p[1]) : 0;
            if (h > 24 || m > 59) continue;
            int time = Math.floorMod((h - 6) * 1000 + m * 1000 / 60, 24000);
            if (!all.contains(time) && all.size() < 12) all.add(time);
        }
        return all;
    }
}
