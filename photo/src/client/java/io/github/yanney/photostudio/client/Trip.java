package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.model.Reel;
import io.github.yanney.photostudio.model.Tape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Le voyage jusqu'à un instant d'une partie filmée : ouvrir son replay, y avancer, attendre le décor, puis ouvrir le studio. */
final class Trip {
    enum Step { OPEN, LOAD, SEEK, SETTLE, LOST }

    /** Le plus long de chaque étape, en ticks. Un gros replay relit jusqu'à cinq minutes de partie pour arriver au bon instant. */
    private static final int LOADING = 90 * 20, SEEKING = 240 * 20, SETTLING = 12 * 20;
    /** Une fois le replay au bon instant, l'écran reçoit encore ce qu'il en a tiré. Il faut avoir vu tant d'images, et tant de ticks, du monde figé. */
    private static final int STILL = 5;

    private final Minecraft mc = Minecraft.getInstance();
    private final Stage stage;
    final Reel reel;
    final int tick;
    final String name;
    private final Runnable then;
    private final WaitScreen screen;
    /** Lue à côté pendant le voyage. */
    private final CompletableFuture<Map<Integer, Tape.Place>> places;
    /** Le replay a fini de rejouer. */
    private CompletableFuture<?> done;
    private Step step = Step.OPEN;
    private int waited, from, still, drawn;
    /** Le jeu a rendu la main après l'ouverture : s'il n'y a pas de monde, c'est qu'elle a échoué. */
    private boolean opened;
    /** L'interface du jeu était déjà cachée, ou {@code null} tant qu'on n'y a pas touché. */
    private Boolean hidden;

    Trip(Stage stage, Reel reel, int tick, String name, Runnable then) {
        this.stage = stage;
        this.reel = reel;
        this.tick = tick;
        this.name = name;
        this.then = then;
        places = CompletableFuture.supplyAsync(() -> Tape.places(reel.file(), tick));
        screen = new WaitScreen(stage, this);
        mc.setScreen(screen);
    }

    Step step() {
        return step;
    }

    /** Où on en est de cette étape, de 0 à 1. */
    float part() {
        if (step != Step.SEEK) return step == Step.SETTLE ? 1 : 0;
        try {
            int at = Projector.at();
            // En arrière, le replay repart d'une image gardée avant l'instant voulu.
            if (at < from) from = at;
            return tick <= from ? 1 : Math.clamp((at - from) / (float) (tick - from), 0, 1);
        } catch (ReflectiveOperationException e) {
            return 0;
        }
    }

    private void to(Step next) {
        step = next;
        waited = still = drawn = 0;
        done = null;
    }

    /** À chaque image de l'attente. */
    void drawn() {
        drawn++;
    }

    private void lost(Throwable why) {
        System.getLogger("photostudio").log(System.Logger.Level.WARNING, "Voyage interrompu à l'étape " + step + " : " + reel.file(), why);
        to(Step.LOST);
        if (mc.screen != screen) mc.setScreen(screen);
    }

    /** À chaque tick du jeu. */
    void tick() {
        waited++;
        try {
            switch (step) {
                case OPEN -> {
                    if (Projector.id().equals(reel.id())) seek();
                    // L'ouverture fige le jeu : l'écran d'attente se dessine d'abord.
                    else if (waited > 2) {
                        to(Step.LOAD);
                        mc.tell(this::open);
                    }
                }
                case LOAD -> {
                    if (mc.level != null && mc.player != null && !loading(mc.screen) && Projector.id().equals(reel.id())) seek();
                    else if (waited > LOADING || opened && waited > 40 && mc.level == null && (mc.screen instanceof TitleScreen || mc.screen instanceof DisconnectedScreen)) lost(null);
                }
                case SEEK -> {
                    if (mc.level == null || waited > SEEKING) lost(null);
                    else if (Projector.there(tick)) to(Step.SETTLE);
                }
                case SETTLE -> {
                    if (mc.level == null || mc.player == null) lost(null);
                    else if (done == null) done = Projector.done();
                    else {
                        still++;
                        if (!done.isDone() || mc.level.tickRateManager().runsNormally()) still = drawn = 0;
                        if (Math.min(still, drawn) >= STILL && places.isDone() && mc.levelRenderer.hasRenderedAllSections() || waited > SETTLING) arrive();
                    }
                }
                case LOST -> {}
            }
        } catch (ReflectiveOperationException e) {
            lost(e);
        }
    }

    private void open() {
        // Annulé entre-temps.
        if (stage.trip() != this) return;
        try {
            Projector.open(reel.file());
            opened = true;
            waited = 0;
        } catch (ReflectiveOperationException e) {
            lost(e);
        }
    }

    /** L'attente du studio remplace ce que le jeu montre pendant qu'il charge. */
    void cover(GuiGraphics graphics) {
        screen.cover(graphics);
    }

    /** Vrai pour les écrans du jeu qu'on traverse entre deux mondes. */
    static boolean loading(Screen s) {
        return s instanceof LevelLoadingScreen || s instanceof ReceivingLevelScreen || s instanceof ProgressScreen || s instanceof GenericMessageScreen || s instanceof ConnectScreen;
    }

    private void seek() throws ReflectiveOperationException {
        // Sinon, le montage de Flashback se dessine par-dessus l'attente.
        if (hidden == null) hidden = mc.options.hideGui;
        mc.options.hideGui = true;
        if (mc.screen != screen) mc.setScreen(screen);
        from = Projector.at();
        Projector.seek(tick);
        to(Step.SEEK);
    }

    /** Rend au jeu ce qu'on lui a pris. */
    void end() {
        if (hidden != null) mc.options.hideGui = hidden;
        hidden = null;
    }

    private void arrive() {
        stage.arrived();
        mc.setScreen(null);
        stage.enter();
        stage.between(() -> {
            Moment.settle(places.join());
            then.run();
        });
    }
}
