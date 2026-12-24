package io.github.yanney.brollstudio.film;

import io.github.yanney.brollstudio.Platform;
import io.github.yanney.brollstudio.actor.Actor;
import io.github.yanney.brollstudio.actor.ActorFrame;
import io.github.yanney.brollstudio.actor.Take;
import io.github.yanney.brollstudio.camera.CameraMove;
import io.github.yanney.brollstudio.camera.CameraPose;
import io.github.yanney.brollstudio.camera.Subject;
import io.github.yanney.brollstudio.math.Ease;
import io.github.yanney.brollstudio.math.Vec;
import io.github.yanney.brollstudio.scene.Scene;
import io.github.yanney.brollstudio.scene.SceneLibrary;
import io.github.yanney.brollstudio.scene.Staging;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fait tourner les plans. Pendant un vrai tournage, le temps du jeu avance d'une fraction fixe à chaque image :
 * la vidéo est fluide même si l'ordinateur ne l'est pas, et un ralenti est vraiment calculé image par image.
 */
public final class Director {
    public enum Phase { IDLE, PREROLL, ROLLING, TAKE_COUNTDOWN, TAKE }

    /** Le temps que les acteurs apparaissent et que leurs animations démarrent. */
    private static final int PREROLL_TICKS = 20;
    private static final int COUNTDOWN_TICKS = 60;
    private static final int MAX_TAKE_TICKS = 20 * 60 * 5;
    /** En dessous, c'est un appui par erreur. */
    private static final int SHORTEST_TAKE = 5;

    private final Platform game;
    private final Settings settings;
    private final Library library;

    private Phase phase = Phase.IDLE;
    private final Deque<Shot> queue = new ArrayDeque<>();
    private Shot shot;
    private boolean record;
    private Runnable whenDone = () -> {};

    private Cast cast = Cast.EMPTY;
    private final List<Actor> actors = new ArrayList<>();
    private int tick;
    private double residual, delta;
    private long lastNanos;
    private int frame;
    private double played;
    private Subject smooth;
    private double smoothAt;
    private double startYaw;
    private double shake;
    private int waited;
    private double free = 1;
    /** La caméra de l'image en cours. */
    private CameraPose pose;

    private Path ffmpeg;
    private Encoder encoder;
    private SoundTrack sounds;
    private Take take;
    private String[] worn;
    private final AtomicInteger saving = new AtomicInteger();

    public Director(Platform game, Settings settings, Library library) {
        this.game = game;
        this.settings = settings;
        this.library = library;
    }

    public Phase phase() {
        return phase;
    }

    public boolean busy() {
        return phase != Phase.IDLE;
    }

    /** Vrai si la caméra du jeu est la nôtre. */
    public boolean filming() {
        return phase == Phase.PREROLL || phase == Phase.ROLLING;
    }

    public boolean recording() {
        return filming() && record;
    }

    /** Le vrai joueur sort du champ quand des acteurs jouent, ou si on l'a demandé. */
    public boolean hidesSelf() {
        return filming() && (!actors.isEmpty() || !settings.showSelf);
    }

    /** Les animaux et Pokémon sauvages qui passent derrière gâcheraient le plan. */
    public boolean hidesWild() {
        return filming() && settings.hideWild;
    }

    public int saving() {
        return saving.get();
    }

    public boolean start(List<Shot> shots, boolean record, Runnable whenDone) {
        if (busy() || shots.isEmpty()) return false;
        if (record) {
            // Cherché une fois pour toute la file : cela peut parcourir le disque.
            ffmpeg = Ffmpeg.find(settings.ffmpeg, game.folder());
            if (ffmpeg == null) {
                game.toast("brollstudio.error.ffmpeg");
                return false;
            }
        }
        this.record = record;
        this.whenDone = whenDone;
        queue.addAll(shots);
        game.begin(record, settings.width(), settings.height);
        next();
        return true;
    }

    public void stop() {
        if (phase == Phase.IDLE) return;
        if (phase == Phase.TAKE || phase == Phase.TAKE_COUNTDOWN) {
            finishTake();
            return;
        }
        queue.clear();
        if (encoder != null) {
            encoder.abort();
            delete(encoder.file);
            encoder = null;
        }
        close();
        game.toast("brollstudio.stopped");
    }

    /** À appeler en quittant le monde : ne touche plus au jeu. */
    public void reset() {
        if (encoder != null) {
            encoder.abort();
            delete(encoder.file);
        }
        encoder = null;
        queue.clear();
        actors.clear();
        // Quitter la partie ne jette pas la prise en cours.
        if (take != null && take.frames.size() >= SHORTEST_TAKE) library.add(take);
        take = null;
        if (filming()) game.end();
        phase = Phase.IDLE;
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // ffmpeg tient peut-être encore le fichier : il restera, incomplet, dans le dossier.
        }
    }

    private void next() {
        clearActors();
        shot = queue.poll();
        if (shot == null) {
            close();
            whenDone.run();
            return;
        }
        prepare(shot);
        tick = shot.from - PREROLL_TICKS;
        for (int i = 0; i < cast.size(); i++) {
            Actor actor = game.spawn(cast.role(i), cast.frame(i, tick));
            if (actor == null) {
                game.toast("brollstudio.error.role", cast.role(i).toString());
                actor = game.spawn(io.github.yanney.brollstudio.actor.Role.SELF, cast.frame(i, tick));
            }
            actors.add(actor);
            for (Take.Equip e : cast.equips(i)) if (e.tick() <= Math.max(0, tick)) actor.equip(e.slot(), e.item());
        }
        // Ce qui a disparu ou apparu avant le début du plan.
        for (int t = 0; t <= tick; t++) for (Scene.Cue c : cast.cues(t)) visibility(c);
        residual = 0;
        frame = -1;
        played = 0;
        shake = 0;
        waited = 0;
        smooth = null;
        pose = null;
        lastNanos = System.nanoTime();
        game.lockServer(record || shot.speed != 1);
        phase = Phase.PREROLL;
    }

    private void prepare(Shot s) {
        cast = Cast.EMPTY;
        long time = settings.lockAmbience ? game.time() : -1;
        int weather = settings.lockAmbience ? game.weather() : -1;
        if (s.source.equals(Shot.TAKES)) {
            cast = Cast.of(library.playable(game.dimension()));
        } else if (s.source.equals(Shot.SCENE)) {
            Vec at = s.origin.equals(Vec.ZERO) ? game.self(1).feet().add(Vec.heading(game.self(1).yaw()).scale(4)) : s.origin;
            double yaw = s.origin.equals(Vec.ZERO) ? game.self(1).yaw() + 180 : s.yaw;
            float look = (float) Ease.wrap(yaw);
            cast = Cast.still(s.roles.getFirst(), new ActorFrame(at.x(), game.ground(at.x(), at.y(), at.z()), at.z(), look, 0, look, ActorFrame.GROUND));
        } else if (s.source.startsWith(Shot.SCENE)) {
            Scene scene = SceneLibrary.byId(s.source.substring(Shot.SCENE.length()), game.cobblemon());
            if (scene != null) {
                cast = Cast.of(scene, s.roles, new Staging(scene, s.origin, s.yaw, game::ground));
                if (scene.time >= 0) time = scene.time;
                if (scene.weather >= 0) weather = scene.weather;
            }
        }
        game.ambience(time, weather);
    }

    private void close() {
        clearActors();
        game.lockServer(false);
        game.clearAmbience();
        game.end();
        phase = Phase.IDLE;
        shot = null;
    }

    private void clearActors() {
        for (Actor a : actors) a.remove();
        actors.clear();
    }

    // ---------------------------------------------------------------- le temps

    /** Le jeu doit-il nous demander combien de ticks passer ? */
    public boolean ownsTime() {
        return filming();
    }

    /** Appelé une fois par image, avant tout le reste. @return le nombre de ticks à jouer maintenant */
    public int advance() {
        double step;
        long now = System.nanoTime();
        double real = Math.min(.1, (now - lastNanos) / 1e9);
        lastNanos = now;
        if (phase == Phase.PREROLL) {
            if (tick < shot.from) return pass(1);
            // Un premier plan sur des morceaux de décor manquants serait à refaire : on attend, mais pas indéfiniment.
            if (!game.ready() && waited++ < 200) return pass(0);
            roll();
        }
        if (phase != Phase.ROLLING) return 0;
        if (record) {
            step = 20 * shot.speed / settings.fps;
            played = ++frame / (double) settings.fps;
            if (frame >= frames()) {
                cut();
                return 0;
            }
        } else {
            step = 20 * shot.speed * real;
            played += real;
            if (played >= shot.seconds) {
                next();
                return 0;
            }
        }
        return pass(step);
    }

    private int pass(double step) {
        delta = step;
        residual += step;
        // La marge évite qu'une somme de fractions (1/3 + 1/3 + 1/3) tombe juste avant l'entier.
        int ticks = (int) (residual + 1e-6);
        residual = Math.max(0, residual - ticks);
        return ticks;
    }

    private int frames() {
        return Math.max(1, (int) Math.round(shot.seconds * settings.fps));
    }

    public float partial() {
        return (float) residual;
    }

    public float delta() {
        return (float) delta;
    }

    private void roll() {
        phase = Phase.ROLLING;
        frame = -1;
        startYaw = front(subject(partial()));
        smooth = null;
        if (!record) return;
        try {
            Path folder = game.folder().resolve("videos");
            Files.createDirectories(folder);
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            Path file = folder.resolve(stamp + "_" + shot.name.replaceAll("[^\\p{L}\\p{N}_-]+", "-") + ".mp4");
            sounds = settings.sounds ? new SoundTrack() : null;
            encoder = new Encoder(ffmpeg, file, settings.width(), settings.height, settings.fps, settings.editing);
        } catch (IOException e) {
            fail(e);
        }
    }

    /** Le plan est fini : ffmpeg termine le fichier pendant qu'on prépare le suivant. */
    private void cut() {
        Encoder done = encoder;
        SoundTrack track = sounds;
        Shot filmed = shot;
        encoder = null;
        sounds = null;
        try {
            game.flush(done);
        } catch (IOException e) {
            done.abort();
            fail(e);
            return;
        }
        saving.incrementAndGet();
        Path tool = ffmpeg;
        Thread.ofPlatform().name("BrollStudio finish").start(() -> {
            String key = "brollstudio.error.encoder";
            try {
                done.finish();
                key = "brollstudio.error.sounds";
                if (track != null && !track.isEmpty()) {
                    String name = done.file.getFileName().toString().replace(".mp4", "_sons.wav");
                    track.render(tool, done.file.resolveSibling(name), filmed.seconds);
                }
                key = "brollstudio.saved";
            } catch (IOException e) {
                System.getLogger("brollstudio").log(System.Logger.Level.ERROR, "Fin de la vidéo", e);
            }
            String message = key;
            saving.decrementAndGet();
            game.onGameThread(() -> game.toast(message, done.file.getFileName().toString()));
        });
        filmed.done = true;
        library.saveQueue();
        next();
    }

    private void fail(IOException e) {
        System.getLogger("brollstudio").log(System.Logger.Level.ERROR, "Tournage interrompu", e);
        queue.clear();
        if (encoder != null) encoder.abort();
        encoder = null;
        close();
        game.toast("brollstudio.error.encoder", "");
    }

    /** L'image est prête et l'interface pas encore dessinée. */
    public void capture() {
        if (phase != Phase.ROLLING || encoder == null || frame < 0) return;
        try {
            game.capture(encoder);
        } catch (IOException e) {
            fail(e);
        }
    }

    // ---------------------------------------------------------------- les acteurs

    /** Au début de chaque tick du jeu, avant que les entités bougent. */
    public void tick() {
        switch (phase) {
            case IDLE -> {}
            case PREROLL, ROLLING -> {
                tick++;
                play(tick);
                shake *= .82;
            }
            case TAKE_COUNTDOWN -> {
                int left = COUNTDOWN_TICKS - tick;
                if (left % 20 == 0 && left > 0) game.toast("brollstudio.countdown", left / 20);
                if (tick++ >= COUNTDOWN_TICKS) {
                    tick = 0;
                    phase = Phase.TAKE;
                    game.toast("brollstudio.take.rolling");
                }
            }
            case TAKE -> {
                sample();
                play(tick++);
                if (tick >= MAX_TAKE_TICKS) finishTake();
            }
        }
    }

    private void play(int t) {
        for (int i = 0; i < actors.size(); i++) {
            actors.get(i).moveTo(cast.frame(i, t));
            for (Take.Equip e : cast.equips(i)) if (e.tick() == t) actors.get(i).equip(e.slot(), e.item());
        }
        for (Scene.Cue c : cast.cues(t)) {
            Actor actor = actors.get(c.actor());
            switch (c.effect()) {
                case HIDE, SHOW -> visibility(c);
                case CRY -> actor.cry();
                case SWING -> {} // porté par la position de l'acteur
                case SHAKE -> shake = 1;
                default -> game.effect(c.effect(), actor.subject(1));
            }
        }
    }

    private void visibility(Scene.Cue c) {
        if (c.effect() == Scene.Effect.HIDE || c.effect() == Scene.Effect.SHOW) actors.get(c.actor()).visible(c.effect() == Scene.Effect.SHOW);
    }

    // ---------------------------------------------------------------- la caméra

    private Subject subject(float partial) {
        if (!actors.isEmpty()) {
            List<Subject> framed = new ArrayList<>();
            for (int i : shot.framed) if (i < actors.size()) framed.add(actors.get(i).subject(partial));
            if (framed.isEmpty()) for (Actor a : actors) framed.add(a.subject(partial));
            return Subject.group(framed);
        }
        Subject target = shot.source.equals(Shot.TARGET) ? game.target(partial) : null;
        return target != null ? target : game.self(partial);
    }

    /** Deux personnages face à face se filment de profil : de face, l'un cacherait l'autre. */
    private double front(Subject s) {
        if (shot.camera() == CameraMove.SIDE || actors.size() < 2 || shot.framed.size() < 2) return s.yaw();
        double turned = Ease.wrap(actors.get(shot.framed.get(1)).subject(1).yaw() - actors.get(shot.framed.get(0)).subject(1).yaw());
        return Math.abs(turned) > 120 ? s.yaw() + 90 : s.yaw();
    }

    public CameraPose camera() {
        CameraMove move = shot.camera();
        Subject now = subject(partial());
        double at = tick + residual;
        // Suit le sujet en douceur, au rythme du jeu : le résultat est le même à 30 ou à 120 images par seconde.
        smooth = smooth == null || phase == Phase.PREROLL ? now : smooth.follow(now, 1 - Math.exp(-(at - smoothAt) * .35));
        smoothAt = at;
        if (phase == Phase.PREROLL) startYaw = front(now);
        double t = phase == Phase.PREROLL ? 0 : record ? frame / (double) Math.max(1, frames() - 1) : played / shot.seconds;
        pose = move.at(Ease.clamp(t), smooth, game.aspect(), shot.distance, startYaw);
        Vec center = smooth.feet().add(0, smooth.height() * .55, 0);
        // Un obstacle rapproche la caméra tout de suite ; elle s'éloigne ensuite sans à-coup.
        double clear = game.clear(center, pose.position());
        free = phase == Phase.PREROLL || clear < free ? clear : Math.min(clear, free + (record ? 20 * shot.speed / settings.fps : .5) * .04);
        if (free < 1) pose = new CameraPose(center.lerp(pose.position(), Math.max(.15, free * .92)), pose.yaw(), pose.pitch(), pose.fov());
        if (shake > .02) {
            pose = new CameraPose(pose.position(), pose.yaw() + Math.sin(at * 2.9) * shake * 1.3, pose.pitch() + Math.sin(at * 3.7 + 1) * shake * 1.6, pose.fov());
        }
        return pose;
    }

    // ---------------------------------------------------------------- les sons et les prises

    /** Un son vient de partir dans le jeu. */
    public void heard(Path ogg, double volume, double pitch, Vec at, double range) {
        if (sounds == null || phase != Phase.ROLLING || frame < 0) return;
        double pan = 0;
        if (at != null) {
            // Demander une nouvelle image à la caméra la ferait avancer une fois de plus à chaque son.
            CameraPose ear = pose != null ? pose : camera();
            Vec to = at.sub(ear.position());
            volume *= Math.clamp(1 - to.length() / range, 0, 1);
            Vec right = Vec.heading(ear.yaw() + 90);
            pan = to.length() < .5 ? 0 : (to.x() * right.x() + to.z() * right.z()) / to.length() * .7;
        }
        sounds.add(new SoundTrack.Hit(frame / (double) settings.fps, ogg, volume, pitch, pan));
    }

    public boolean wantsSounds() {
        return sounds != null && phase == Phase.ROLLING;
    }

    public void startTake(String role) {
        if (busy()) return;
        take = new Take();
        take.role = role;
        take.dimension = game.dimension();
        worn = new String[6];
        cast = Cast.of(library.playable(game.dimension()));
        for (int i = 0; i < cast.size(); i++) {
            Actor a = game.spawn(cast.role(i), cast.frame(i, 0));
            actors.add(a != null ? a : game.spawn(io.github.yanney.brollstudio.actor.Role.SELF, cast.frame(i, 0)));
        }
        tick = 0;
        phase = Phase.TAKE_COUNTDOWN;
    }

    private void sample() {
        take.frames.add(game.sample());
        for (int slot = 0; slot < worn.length; slot++) {
            String item = game.equipment(slot);
            if (item.equals(worn[slot])) continue;
            worn[slot] = item;
            take.equips.add(new Take.Equip(tick, slot, item));
        }
    }

    private void finishTake() {
        clearActors();
        phase = Phase.IDLE;
        Take done = take;
        take = null;
        if (done.frames.size() < SHORTEST_TAKE) return;
        library.add(done);
        game.toast("brollstudio.take.saved", done.name, String.format("%.1f", done.ticks() / 20.0));
    }
}
