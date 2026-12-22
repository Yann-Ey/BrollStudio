package io.github.yanney.photostudio.model;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** La liste des images d'une photo, dans l'ordre où elles sont prises. */
public record Shoot(String look, Kind kind, int figure, Batch batch, String file) {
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
        DEPTH
    }

    /** Au-delà, c'est une foule : une image par personne ne sert à rien. */
    static final int EACH = 24;

    public static List<Shoot> plan(PhotoSettings s, PhotoScene scene, List<String> looks, Function<Figure, String> name) {
        List<Figure> cast = scene.figures.stream().filter(f -> !f.hidden).toList();
        // Le rendu sans shader d'abord : il n'y a rien à attendre et la profondeur y est la plus nette.
        List<String> order = new ArrayList<>(looks);
        order.sort(java.util.Comparator.comparing(l -> !l.equals(PhotoSettings.PLAIN)));
        List<Shoot> all = new ArrayList<>();
        // Changer de shader est lent : toutes les variantes d'un rendu se suivent.
        for (String look : order) for (Batch batch : Batch.all(scene, s.views, Batch.hours(s.hours), Batch.numbers(s.fovs, 5, 110))) {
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
        }
        return all;
    }

    static String slug(String s) {
        String ascii = java.text.Normalizer.normalize(s.replaceFirst("(?i)\\.zip$", ""), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String clean = ascii.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return clean.isEmpty() ? "image" : clean.length() > 40 ? clean.substring(0, 40) : clean;
    }
}
