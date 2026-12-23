package io.github.yanney.photostudio.model;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Des images mises côte à côte à la taille où YouTube les montre, pour choisir la miniature. */
public final class Compare {
    /** Au-delà, elles seraient bien plus petites que sur YouTube. */
    public static final int MOST = 6;
    /**
     * Le cadre d'une miniature sur YouTube, en pixels de l'écran : sur l'accueil, puis dans les suggestions à côté d'une
     * vidéo. Une vidéo en largeur le remplit d'un bord à l'autre, un Short de haut en bas.
     */
    public static final int[] LARGE = {360, 373}, SMALL = {168, 174};

    /**
     * Une image à comparer.
     * @param version la version de la scène ouverte qu'elle montre, ou -1 pour une photo de l'album
     * @param photo   la photo dont elle vient, {@code null} pour une version
     */
    public record Card(Path image, int version, Album.Photo photo) {}

    public final List<Card> cards = new ArrayList<>();
    /** Le titre de la vidéo, montré sous chaque image. */
    public String title = "";

    /** La taille d'une image dans un de ces cadres. @param room la largeur qui reste, en pixels de l'écran */
    public static int[] size(double aspect, int[] frame, int room) {
        int w = Math.max(1, Math.min(Math.min(frame[0], room), (int) Math.round(frame[1] * aspect)));
        return new int[] {w, Math.max(1, (int) Math.round(w / aspect))};
    }

    public boolean has(Path image) {
        return cards.stream().anyMatch(c -> c.image.equals(image));
    }

    /** Vrai si une image de cette photo est choisie. */
    public boolean has(Album.Photo photo) {
        return cards.stream().anyMatch(c -> from(c, photo));
    }

    private static boolean from(Card c, Album.Photo photo) {
        return c.photo != null && c.photo.folder().equals(photo.folder());
    }

    /** Le rang de cette image parmi celles de la même photo, à partir de 1, ou 0 si elle est la seule. */
    public int rank(Card card) {
        if (card.photo == null) return 0;
        List<Card> same = cards.stream().filter(c -> from(c, card.photo)).toList();
        return same.size() < 2 ? 0 : same.indexOf(card) + 1;
    }

    /** Ajoute cette image de l'album, ou l'enlève. @return faux s'il n'y a plus de place */
    public boolean toggle(Album.Photo photo, Path image) {
        if (cards.removeIf(c -> c.image.equals(image))) return true;
        forgetVersions();
        if (cards.size() >= MOST) return false;
        cards.add(new Card(image, -1, photo));
        return true;
    }

    /**
     * Ajoute une photo de l'album, ou l'enlève. D'une série, toutes les images entières viennent : une par version, par vue ou par lumière.
     * @param small sa petite image, pour une photo qui n'a que des fichiers Photoshop
     * @return faux s'il n'y a pas eu de place pour tout
     */
    public boolean toggle(Album.Photo photo, List<Path> whole, Path small) {
        if (cards.removeIf(c -> from(c, photo))) return true;
        forgetVersions();
        List<Path> all = whole.isEmpty() ? List.of(small) : whole;
        for (Path image : all) if (cards.size() < MOST) cards.add(new Card(image, -1, photo));
        return cards.size() < MOST || has(all.getLast());
    }

    /** Les versions photographiées un instant plus tôt ne montrent plus la scène dès qu'on y retouche. */
    public void forgetVersions() {
        cards.removeIf(c -> c.version >= 0);
    }
}
