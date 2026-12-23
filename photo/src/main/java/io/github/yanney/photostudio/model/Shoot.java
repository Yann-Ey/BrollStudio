package io.github.yanney.photostudio.model;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** La liste des images d'une photo, dans l'ordre où elles sont prises. */
public record Shoot(String look, Kind kind, int figure, Batch batch, String file, int frame) {
    public enum Kind {
        /** Tout ensemble. */
        WHOLE,
        /** Le décor sans les personnages. */
        EMPTY,
        /** Tout, sauf le ciel qui devient transparent. */
        SKYLESS,
        /** Tous les personnages, fond transparent. */
        GROUP,
        /** Un seul personnage, fond transparent. */
        ONE,
        /** Carte de profondeur, pour flouter ou ajouter de la brume dans Photoshop. */
        DEPTH,
        /** L'ombre des personnages sur le décor, sans eux, fond transparent. */
        SHADOW,
        /** Une image d'un clip : tous les personnages en mouvement, fond transparent. */
        CLIP
    }

    public Shoot(String look, Kind kind, int figure, Batch batch, String file) {
        this(look, kind, figure, batch, file, 0);
    }

    /** Au-delà, c'est une foule : une image par personne ne sert à rien. */
    static final int EACH = 24;

    public static List<Shoot> plan(PhotoSettings s, PhotoScene scene, List<String> looks, Function<Figure, String> name) {
        // Chaque version peut avoir ses propres personnages et ses propres vues.
        List<PhotoScene> versions = new ArrayList<>();
        for (int v = 0; s.versions && v < scene.versions(); v++) {
            PhotoScene c = PhotoScene.fromJson(scene.toJson());
            c.toVariant(v);
            versions.add(c);
        }
        if (versions.size() < 2) versions = List.of(scene);
        // Le rendu sans shader d'abord : il n'y a rien à attendre et la profondeur y est la plus nette.
        List<String> order = new ArrayList<>(looks);
        order.sort(java.util.Comparator.comparing(l -> !l.equals(PhotoSettings.PLAIN)));
        List<Shoot> all = new ArrayList<>();
        // Changer de shader est lent : toutes les variantes d'un rendu se suivent.
        for (String look : order) for (PhotoScene version : versions) for (Batch one : Batch.all(version, s.views, Batch.hours(s.hours), Batch.numbers(s.fovs, 5, 110))) {
            List<Figure> cast = version.figures.stream().filter(f -> !f.hidden).toList();
            Batch batch = version == scene ? one : new Batch(one.camera(), one.hour(), "_version-" + label(version) + one.suffix(), version.variant);
            String prefix = (look.equals(PhotoSettings.PLAIN) ? "sans-shader" : slug(look)) + batch.suffix();
            // Le décor avant les personnages : il sert à savoir ce qui passe devant eux.
            if (s.empty) all.add(new Shoot(look, Kind.EMPTY, 0, batch, prefix + "_2-decor"));
            if (s.whole) all.add(new Shoot(look, Kind.WHOLE, 0, batch, prefix + "_1-tout"));
            if (s.skyless) all.add(new Shoot(look, Kind.SKYLESS, 0, batch, prefix + "_5-sans-ciel"));
            // La profondeur ne dépend pas des couleurs : une seule par vue suffit.
            if (s.depth && look.equals(order.getFirst())) all.add(new Shoot(look, Kind.DEPTH, 0, batch, "profondeur" + batch.suffix()));
            if (s.group && !cast.isEmpty()) all.add(new Shoot(look, Kind.GROUP, 0, batch, prefix + "_3-sujet"));
            // Avec un seul personnage, son image serait la même que celle du sujet.
            if (s.each && (cast.size() > 1 || !s.group) && cast.size() <= EACH) {
                int n = 0;
                for (Figure f : cast) all.add(new Shoot(look, Kind.ONE, f.id, batch, prefix + "_4-" + ++n + "-" + slug(name.apply(f))));
            }
            if (s.shadow && !cast.isEmpty()) all.add(new Shoot(look, Kind.SHADOW, 0, batch, prefix + "_6-ombre"));
            if (s.shadow && s.each && cast.size() > 1 && cast.size() <= EACH) {
                int n = 0;
                for (Figure f : cast) all.add(new Shoot(look, Kind.SHADOW, f.id, batch, prefix + "_6-ombre-" + ++n + "-" + slug(name.apply(f))));
            }
        }
        return all;
    }

    private static String label(PhotoScene version) {
        String name = version.variants.get(version.variant).name;
        return name.isBlank() ? String.valueOf((char) ('a' + version.variant)) : slug(name);
    }

    /** Un clip par rendu, vu de la caméra actuelle. @param name début du nom des fichiers */
    public static List<Shoot> clip(PhotoSettings s, PhotoScene scene, List<String> looks, String name) {
        List<Shoot> all = new ArrayList<>();
        if (scene.figures.stream().allMatch(f -> f.hidden)) return all;
        Batch batch = new Batch(scene.camera.copy(), scene.hour, "");
        for (String look : looks) {
            String file = name + "_" + (look.equals(PhotoSettings.PLAIN) ? "sans-shader" : slug(look));
            for (int i = 0; i < Math.round(s.clip * s.clipRate); i++) all.add(new Shoot(look, Kind.CLIP, 0, batch, file, i));
        }
        return all;
    }

    /** La scène à cet instant du clip. Une attaque part de son début ; une foule garde ses décalages. */
    public static void advance(PhotoScene from, PhotoScene to, PhotoSettings s, int frame) {
        float time = (float) frame / s.clipRate;
        for (int i = 0; i < from.figures.size(); i++) {
            Figure a = from.figures.get(i), b = to.figures.get(i);
            b.alive = false;
            b.moment = a.action.isEmpty() ? a.moment + time : time;
            if (s.clipTurn) b.yaw = a.yaw + 360 * time / s.clip;
        }
    }

    public static String slug(String s) {
        String ascii = java.text.Normalizer.normalize(s.replaceFirst("(?i)\\.zip$", ""), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String clean = ascii.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return clean.isEmpty() ? "image" : clean.length() > 40 ? clean.substring(0, 40) : clean;
    }
}
