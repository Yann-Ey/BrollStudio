package io.github.yanney.brollstudio;

import io.github.yanney.brollstudio.actor.Actor;
import io.github.yanney.brollstudio.actor.ActorFrame;
import io.github.yanney.brollstudio.actor.Role;
import io.github.yanney.brollstudio.camera.CameraPose;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.film.Encoder;
import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.moment.Fight;
import io.github.yanney.brollstudio.scene.Scene;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** Tout ce qui dépend de la version de Minecraft. Une implémentation par version, le reste est commun. */
public interface Platform {
    Path folder();

    boolean cobblemon();

    /** Un jeu de meurtre en manches est-il installé ? */
    default boolean mystery() {
        return false;
    }

    String dimension();

    /** L'identifiant du joueur. */
    java.util.UUID player();

    Subject self(float partial);

    /** Ce que le joueur visait en ouvrant le menu, ou {@code null} s'il a disparu. */
    Subject target(float partial);

    /** Ce qui compte autour du joueur (un shiny, son adversaire, ce qu'il regarde), ou {@code null}. */
    Subject watched();

    /** L'identifiant de ce dernier {@link #watched}, si c'est un Pokémon ou un animal et pas un autre joueur. {@code null} sinon. */
    java.util.UUID watchedId();

    /** La vedette du dernier moment (le shiny, le Pokémon qu'on attrape), même derrière un arbre ou loin du joueur. {@code null} si elle n'est plus là. */
    Subject star();

    /** L'identifiant de cette vedette, ou {@code null}. */
    java.util.UUID starId();

    /** Ce personnage, là où l'image en cours le montre, ou {@code null} s'il n'est pas là. */
    Subject entity(java.util.UUID id);

    /** La caméra de l'image en cours, et son angle de vue vertical. */
    CameraPose view();

    /** Ceux qui, autour du joueur, sont assez grands pour boucher l'image. */
    List<Subject> crowd();

    /** Le combat Pokémon du joueur, ou {@code null}. */
    Fight fight();

    /** Y a-t-il un bloc quelque part dans cette colonne ? */
    boolean solid(int x, int z);

    /** Le joueur en ce moment, pour enregistrer une prise. */
    ActorFrame sample();

    /** Objet tenu ou porté, sous la forme de son identifiant. 0 et 1 : mains, 2 à 5 : armure. */
    String equipment(int slot);

    /** @return {@code null} si ce rôle n'existe pas dans le jeu. */
    Actor spawn(Role role, ActorFrame at);

    double ground(double x, double y, double z);

    /** Part du trajet libre entre deux points, de 0 à 1. */
    double clear(Vec from, Vec to);

    void effect(Scene.Effect effect, Subject at);

    /** Heure et météo, seulement à l'écran. -1 garde celle du monde. */
    void ambience(long time, int weather);

    long time();

    int weather();

    void clearAmbience();

    /** Cache l'interface et, pour un vrai tournage, règle la taille de l'image. */
    void begin(boolean record, int width, int height);

    void end();

    /** Copie l'image affichée vers l'encodeur, sans l'interface. */
    void capture(Encoder encoder) throws IOException;

    /** Attend les images encore en route depuis la carte graphique. */
    void flush(Encoder encoder) throws IOException;

    /** Le serveur local avance d'un tick quand le film avance d'un tick. */
    void lockServer(boolean locked);

    /** Tout le décor visible est-il construit ? */
    boolean ready();

    double aspect();

    void closeMenu();

    void openMenu();

    /** Message au-dessus de la barre d'objets. */
    void toast(String key, Object... args);

    String text(String key, Object... args);

    void openFolder(Path folder);

    List<String> suggest(String typed);

    void onGameThread(Runnable task);

    String version();

    /** Le nom du monde ou du serveur. */
    String worldName();

    /** L'âge du monde en ticks, nuits passées comprises ou non. */
    long worldAge();

    /** Où en sont la souris et l'écran, hors d'une partie : tant que ça ne change pas, personne n'est là. {@code null} ailleurs. */
    String stillness();

    /** L'écran de chargement est-il encore là ? */
    boolean loading();

    /** Ouvert sur un monde ou un replay ? */
    boolean playing();

    /** Quitte le replay, vers l'écran titre. */
    void leave();

    /** L'image affichée, sans attendre : elle arrive quand la carte graphique l'a rendue. */
    void picture(Consumer<BufferedImage> done);
}
