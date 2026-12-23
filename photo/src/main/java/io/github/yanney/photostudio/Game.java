package io.github.yanney.photostudio;

import io.github.yanney.photostudio.model.Face;
import io.github.yanney.photostudio.model.FacePaint;
import io.github.yanney.photostudio.model.Figure;
import io.github.yanney.photostudio.model.Fit;
import io.github.yanney.photostudio.model.PhotoScene;
import io.github.yanney.photostudio.model.PhotoSettings;
import io.github.yanney.photostudio.model.Reel;
import io.github.yanney.photostudio.model.Scout;
import io.github.yanney.photostudio.model.Shoot;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** Ce que le studio demande à Minecraft. */
public interface Game {
    /** Un membre du personnage choisi. @param key son chemin dans le modèle, gardé dans la scène, @param folds a un coude ou un genou */
    record Part(String key, String name, boolean folds) {}

    String text(String key, Object... args);

    /** La traduction, ou {@code null} s'il n'y en a pas. */
    String textOrNull(String key);

    /** Le nom lisible d'une pose de modèle comme {@code battle-standing}. */
    String poseName(String pose);

    List<Part> parts(Figure f);

    /** Les poses propres au jeu : celles de Cobblemon pour un Pokémon, accroupi pour un joueur. */
    List<String> stances(Figure f);

    /** Animations de Cobblemon qu'on peut arrêter : cri, attaque… */
    List<String> actions(Figure f);

    /** Tout ce qu'on peut ajouter d'un type, comme {@code mob:} : la liste des rôles. */
    List<String> catalog(String kind);

    /** Le nom affiché par le jeu, dans la langue du joueur. */
    String roleName(String role);

    /** Dessine une petite image carrée de ce rôle : la tête d'un joueur, le portrait d'un Pokémon, un objet. */
    void icon(String role, int x, int y, int size);

    /** Dessine la tête d'un joueur avec cette expression, ou la sienne si elle est {@code null}. */
    void face(Figure f, Face face, int x, int y, int size);

    /** Ce qu'on reconnaît sur le visage du skin d'un joueur : la couleur de ses yeux, de sa peau… {@code null} s'il n'est pas lisible. */
    FacePaint.Traits features(Figure f);

    /** Vrai si ce corps sait porter lui-même une armure et tenir un objet dans chaque main. */
    boolean human(Figure f);

    /** Vrai si cet objet est fait pour cette case d'équipement : un casque pour la tête, une arme pour la main. */
    boolean suits(String role, int slot);

    /** Écrit dans le dossier {@code textures} l'image que porte ce personnage, pour la repeindre. */
    void copyTexture(Figure f);

    /** Dessine une image du dossier {@code guides}, étirée. @param strength opacité de 0 à 1 */
    void guide(String name, int x, int y, int w, int h, float strength);

    /** Les images et constructions déposées par le joueur. */
    List<String> files(String folder);

    /** Un réglage propre à un bloc, comme {@code facing} ou {@code lit}, ou à une espèce de Pokémon : son sexe, sa forme. */
    record Trait(String name, String value, List<String> values) {}

    List<Trait> traits(Figure f);

    /** Le même bloc, ou le même Pokémon, avec un autre réglage. */
    String withTrait(String role, String name, String value);

    /** Ce qui se règle sur un objet porté : motif d'armure, teinture, arbalète chargée. */
    List<Trait> gearTraits(String item);

    /** Le même objet avec un autre réglage, vide pour l'enlever. */
    String withGear(String item, String name, String value);

    /** Le nom affiché d'un de ces réglages. */
    String gearValue(String name, String value);

    /** Ce qu'il faut savoir d'une attaque. @param length en secondes, @param aims vrai si elle vise quelqu'un, @param hits vrai si la cible reçoit quelque chose, @param acts vrai si quelqu'un joue une animation, @param effect vrai si elle reste autour de quelqu'un, comme un soin ou une brûlure */
    record Attack(float length, boolean aims, boolean hits, boolean acts, boolean effect) {}

    /** @return {@code null} si cette attaque n'existe pas dans le jeu */
    Attack attack(Figure f);

    /** L'instant d'une attaque où il y a le plus à voir. À n'utiliser que dans {@link #between}. */
    float strongest(Figure attack);

    /** Vrai pour ce qui a un couvercle ou un faisceau à ouvrir. */
    boolean opens(Figure f);

    /** Recopie dans un fichier les blocs entre deux coins. */
    void copyBlocks(String name);

    /** Le bloc visé au milieu de la vue devient un coin de la zone à recopier. */
    void aimCorner(boolean first);

    /** Les coordonnées de ce coin, ou un tiret. */
    String corner(boolean first);

    /** Le bloc visé au milieu de la vue : x, y, z ; ou {@code null}. */
    int[] aimed();

    /** Le nom d'une touche du clavier. */
    String keyName(int key);

    /** Des mots en plus pour la recherche : le type d'un Pokémon, hostile ou aquatique pour un mob. */
    String keywords(String role);

    List<String> suggestRole(String typed);

    List<String> suggestItem(String typed);

    /** Les shaders installés, vide sans Iris. */
    List<String> shaders();

    /** Le shader en cours, vide s'il n'y en a pas. */
    String shader();

    void shader(String pack);

    /** Un joueur en pied, de face ou de dos, dessiné d'après son skin. @param x le milieu @param y le haut de la tête */
    void body(String role, boolean back, int x, int y, int tall);

    /** Pose un nouveau personnage là où la caméra regarde. */
    void bringInFront(Figure f);

    /** Les joueurs, Pokémon et mobs présents autour de la caméra, tels qu'ils sont à cet instant. */
    List<Figure> around();

    /** Vrai si Flashback est là : sans lui, pas de partie filmée à relire. */
    boolean replays();

    /** Les dossiers des profils où chercher des parties filmées, celui-ci d'abord. */
    List<Path> profiles();

    /** Les mods de ce profil, pour savoir quelles parties il sait relire. */
    Reel.Installed installed();

    /** Le numéro de la partie filmée où l'on est, vide ailleurs. */
    String replay();

    /** Vrai dans un vrai monde ou sur un serveur : aller dans un replay le quitte. */
    boolean playing();

    /**
     * Ferme le studio, va à cet instant de cette partie filmée, puis rouvre le studio et fait la suite entre deux images.
     * @param name ce qu'on va voir, pour l'écran d'attente
     */
    void travel(Reel reel, int tick, String name, Runnable then);

    /** Ce que le joueur a sous les yeux : la vue d'où part une nouvelle scène. */
    PhotoScene.Shot viewer();

    /** Tous ceux qu'on voit autour du joueur, et ce qu'ils font là. */
    List<Scout.Seen> seen();

    void toGround(Figure f);

    /** Vrai s'il y a la place pour ce personnage. @param like un personnage déjà dans la scène, de la même espèce */
    boolean fits(Figure f, Figure like);

    /** Le bloc sous ses pieds, comme {@code grass_block}. */
    String below(Figure f);

    void lookAtCamera(Figure f, boolean headOnly);

    /** Tourne un personnage vers le milieu de quelques autres. */
    void lookAt(Figure f, List<Figure> others, boolean headOnly);

    /** Fait ceci entre deux images du jeu : c'est le seul moment où l'on peut dessiner à part. */
    void between(Runnable what);

    /** Ce qu'une caméra verrait de ces personnages. À n'utiliser que dans {@link #between}. */
    Fit.Eye sight(List<Figure> who);

    int worldHour();

    /** Le sens d'où vient la lumière du ciel avant qu'on le tourne, voir {@link io.github.yanney.photostudio.model.Sunlight#heading}. */
    float sunHeading();

    /** @param how la taille et la qualité des images */
    void shoot(List<Shoot> list, Path folder, PhotoSettings how);

    /** Images déjà prises et total, ou {@code null} si aucune photo n'est en cours. */
    int[] shooting();

    void openFolder(Path folder);

    /** Ouvre un fichier avec le logiciel que l'ordinateur lui réserve : Photoshop pour un {@code .psd}. */
    void openFile(Path file);

    /** Garde une petite image de ce que la caméra voit en ce moment, sans le menu. */
    void snapshot(Path to);

    /**
     * Montre une image au milieu de ce cadre, sans la déformer. Elle est lue à côté : le jeu ne s'arrête pas.
     * @param small où est sa petite image, ou {@code null} pour montrer {@code from} en grand
     * @param from  l'image entière, d'où l'on tire la petite si elle manque ; {@code null} s'il n'y en a pas
     */
    Shown picture(Path small, Path from, int x, int y, int w, int h);

    /**
     * Montre une miniature à sa vraie taille sur YouTube, au pixel près : comme sur l'accueil, puis comme à côté d'une vidéo.
     * Elle est réduite si la largeur manque, et la seconde attend d'avoir la place.
     * @param title le titre de la vidéo, ou vide
     * @param light sur le fond clair du site
     */
    Shown card(Path image, String title, boolean light, int x, int y, int w, int h);

    /** Une image demandée : à l'écran, en train d'arriver, ou impossible à montrer. */
    enum Shown { YES, SOON, NEVER }

    /**
     * Télécharge un skin dans le dossier des skins.
     * @param typed un pseudo, un lien vers l'image, ou la page d'un site de skins
     * @param done  reçoit le nom du fichier, seulement si tout s'est bien passé
     */
    void fetchSkin(String typed, Consumer<String> done);

    /** Vrai pendant qu'un skin arrive. */
    boolean fetching();

    /** Une règle du jeu, comme {@code doDaylightCycle}. */
    record Rule(String id, boolean on) {}

    /** Les règles qu'on a le droit de changer : aucune sur le serveur de quelqu'un d'autre. */
    List<Rule> rules();

    void rule(String id, boolean on);

    /** Le nom du dossier de ce monde, vide sur le serveur de quelqu'un d'autre. */
    String world();

    /** Écrit la scène pour Blockbench puis l'ouvre. */
    void bench(Path file, String name);

    boolean benching();
}
