package io.github.yanney.photostudio.model;

import io.github.yanney.photostudio.math.Vec;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/** La liste des images d'une photo, dans l'ordre où elles sont prises. */
public record Shoot(String look, Kind kind, Who who, Batch batch, String file, int frame) {
    /** Qui est sur l'image : son numéro, ou 0 pour tout le monde, son nom, et à combien de blocs de la caméra il est. */
    public record Who(int id, String name, double far) {
        public static final Who ALL = new Who(0, "", 0);
    }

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
        CLIP,
        /** Les personnages dans le décor, sans leurs attaques. Jamais enregistrée : elle sert à détacher les flammes de ce qu'on voit au travers. */
        CALM,
        /** La lumière que les attaques répandent autour d'elles avec un shader, à ajouter par-dessus tout le reste, fond transparent. */
        GLOW
    }

    public Shoot(String look, Kind kind, Who who, Batch batch, String file) {
        this(look, kind, who, batch, file, 0);
    }

    /** Le numéro du seul personnage montré, ou 0 pour tous. */
    public int figure() {
        return who.id;
    }

    /** Le nom du fichier Photoshop où cette image devient un calque. Les lumières d'une même photo y sont ensemble. */
    public String sheet() {
        return label(look) + batch.name() + "_calques";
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
        Set<String> measured = new HashSet<>();
        // Changer de shader est lent : toutes les variantes d'un rendu se suivent.
        for (String look : order) for (PhotoScene version : versions) for (Batch one : Batch.all(version, s.views, Batch.hours(s.hours), Batch.numbers(s.fovs, 5, 110), s.lights)) {
            Batch batch = version == scene ? one : one.of(version.variant, label(version));
            List<Who> cast = new ArrayList<>();
            Set<Integer> attacks = new HashSet<>();
            for (Figure f : version.figures) {
                if (f.hidden) continue;
                // Le calque d'une attaque passe devant les autres : son masque y cache ce qui est derrière un personnage.
                cast.add(new Who(f.id, name.apply(f), f.isAttack() ? 0 : new Vec(f.x, f.y, f.z).sub(batch.camera().position()).length()));
                if (f.isAttack()) attacks.add(f.id);
            }
            String prefix = label(look) + batch.suffix();
            // Le décor avant les personnages : il sert à savoir ce qui passe devant eux.
            if (s.empty) all.add(new Shoot(look, Kind.EMPTY, Who.ALL, batch, prefix + "_2-decor"));
            // Sans personne, ce serait deux fois la même image.
            if (s.whole && !(s.empty && cast.isEmpty())) all.add(new Shoot(look, Kind.WHOLE, Who.ALL, batch, prefix + "_1-tout"));
            if (s.skyless) all.add(new Shoot(look, Kind.SKYLESS, Who.ALL, batch, prefix + "_5-sans-ciel"));
            // La profondeur ne dépend ni des couleurs ni de la lumière : une seule par vue suffit.
            if (s.depth && look.equals(order.getFirst()) && measured.add(batch.name())) all.add(new Shoot(look, Kind.DEPTH, Who.ALL, batch, "profondeur" + batch.name()));
            if (s.group && !cast.isEmpty()) all.add(new Shoot(look, Kind.GROUP, cast.size() > 1 ? Who.ALL : new Who(0, cast.getFirst().name, 0), batch, prefix + "_3-sujet"));
            if (s.glow && (s.group || s.each) && !attacks.isEmpty() && !look.equals(PhotoSettings.PLAIN)) all.add(new Shoot(look, Kind.GLOW, Who.ALL, batch, prefix + "_7-lueur"));
            // Avec un seul personnage, son image serait la même que celle du sujet.
            if (s.each && (cast.size() > 1 || !s.group) && cast.size() <= EACH) {
                int n = 0;
                for (Who who : cast) all.add(new Shoot(look, Kind.ONE, who, batch, prefix + "_4-" + ++n + "-" + slug(who.name)));
            }
            // Des flammes n'ont pas d'ombre.
            List<Who> solid = cast.stream().filter(w -> !attacks.contains(w.id)).toList();
            if (s.shadow && !solid.isEmpty()) all.add(new Shoot(look, Kind.SHADOW, Who.ALL, batch, prefix + "_6-ombre"));
            if (s.shadow && s.each && solid.size() > 1 && solid.size() <= EACH) {
                int n = 0;
                for (Who who : solid) all.add(new Shoot(look, Kind.SHADOW, who, batch, prefix + "_6-ombre-" + ++n + "-" + slug(who.name)));
            }
        }
        return all;
    }

    /** L'image qui montre le mieux cette photo, plutôt avec un shader ; {@code null} pour un clip. */
    public static Shoot cover(List<Shoot> plan) {
        for (Kind kind : List.of(Kind.WHOLE, Kind.SKYLESS, Kind.GROUP, Kind.ONE, Kind.EMPTY, Kind.DEPTH, Kind.SHADOW)) {
            Shoot found = null;
            for (Shoot s : plan) if (s.kind == kind && (found == null || found.look.equals(PhotoSettings.PLAIN) && !s.look.equals(PhotoSettings.PLAIN))) found = s;
            if (found != null) return found;
        }
        return null;
    }

    private static String label(String look) {
        return look.equals(PhotoSettings.PLAIN) ? "sans-shader" : slug(look);
    }

    private static String label(PhotoScene version) {
        String name = version.variants.get(version.variant).name;
        return name.isBlank() ? String.valueOf((char) ('a' + version.variant)) : slug(name);
    }

    /** Un clip par rendu, vu de la caméra actuelle. @param name début du nom des fichiers */
    public static List<Shoot> clip(PhotoSettings s, PhotoScene scene, List<String> looks, String name) {
        List<Shoot> all = new ArrayList<>();
        if (scene.figures.stream().allMatch(f -> f.hidden)) return all;
        Batch batch = new Batch(scene.camera.copy(), scene.hour);
        for (String look : looks) for (int i = 0; i < Math.round(s.clip * s.clipRate); i++) all.add(new Shoot(look, Kind.CLIP, Who.ALL, batch, name + "_" + label(look), i));
        return all;
    }

    /** La scène à cet instant du clip. Une attaque part de son début ; une foule garde ses décalages. */
    public static void advance(PhotoScene from, PhotoScene to, PhotoSettings s, int frame) {
        float time = (float) frame / s.clipRate;
        for (int i = 0; i < from.figures.size(); i++) {
            Figure a = from.figures.get(i), b = to.figures.get(i);
            b.alive = false;
            b.moment = a.action.isEmpty() && !a.isAttack() ? a.moment + time : time;
            if (s.clipTurn) b.yaw = a.yaw + 360 * time / s.clip;
        }
    }

    public static String slug(String s) {
        String ascii = java.text.Normalizer.normalize(s.replaceFirst("(?i)\\.zip$", ""), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String clean = ascii.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return clean.isEmpty() ? "image" : clean.length() > 40 ? clean.substring(0, 40) : clean;
    }
}
