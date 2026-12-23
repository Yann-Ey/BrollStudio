package io.github.yanney.photostudio.client;

import io.github.yanney.photostudio.ui.Fair;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** Ce qu'on voit pendant qu'un replay s'ouvre et avance jusqu'au temps fort. */
final class WaitScreen extends BoardScreen {
    private static final int BACK = 0xFF141119, WELL = 0xFF241F2C, DIM = 0xFF9C92AA, BAR = 200, OVER = 400;

    private final Stage stage;
    private final Trip trip;

    WaitScreen(Stage stage, Trip trip) {
        super(Component.translatable("photostudio.title"));
        this.stage = stage;
        this.trip = trip;
    }

    /** Se montre par-dessus un écran de chargement du jeu, qui ne dit rien de ce qui se passe. */
    void cover(GuiGraphics graphics) {
        width = graphics.guiWidth();
        height = graphics.guiHeight();
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, OVER);
        render(graphics, 0, 0, 0);
        graphics.pose().popPose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        g = graphics;
        trip.drawn();
        int accent = 0xFF000000 | stage.studio.settings.accent, x = width / 2, y = height / 2;
        fill(0, 0, width, height, BACK);
        Fair.centered(this, Fair.fit(this, trip.name, width - 40), x, y - 30, accent);
        boolean lost = trip.step() == Trip.Step.LOST;
        Fair.centered(this, Fair.fit(this, stage.text("photostudio.trip." + trip.step().name().toLowerCase(java.util.Locale.ROOT)), width - 20), x, y - 12, Fair.CREAM);
        if (!lost) {
            fill(x - BAR / 2, y + 6, x + BAR / 2, y + 10, WELL);
            fill(x - BAR / 2, y + 6, x - BAR / 2 + Math.round(BAR * trip.part()), y + 10, accent);
        }
        // Pendant un chargement du jeu, Échap ne fait rien.
        if (minecraft.screen == this) Fair.centered(this, stage.text(lost ? "photostudio.trip.back" : "photostudio.trip.cancel"), x, y + 24, DIM);
    }

    /** Le monde est caché, mais il continue : c'est lui qu'on attend. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        stage.arrived();
        minecraft.setScreen(minecraft.level == null ? new TitleScreen() : null);
    }
}
