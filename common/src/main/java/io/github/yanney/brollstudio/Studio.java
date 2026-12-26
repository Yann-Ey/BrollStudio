package io.github.yanney.brollstudio;

import io.github.yanney.brollstudio.film.Director;
import io.github.yanney.brollstudio.film.Library;
import io.github.yanney.brollstudio.film.Settings;
import io.github.yanney.brollstudio.film.Shot;
import io.github.yanney.brollstudio.link.Link;
import io.github.yanney.brollstudio.moment.Moments;
import io.github.yanney.brollstudio.moment.ObsFile;
import io.github.yanney.brollstudio.moment.Plan;
import io.github.yanney.brollstudio.sort.Card;
import io.github.yanney.brollstudio.sort.Deck;

import java.util.Comparator;
import java.util.List;

/** Le mod vu de loin : réglages, bibliothèque et réalisateur. Chaque version de Minecraft en crée un seul. */
public final class Studio {
    public final Platform game;
    public final Settings settings;
    public final Library library;
    public final Director director;
    public final Moments moments;
    /** Les plans à trier, et ce que le joueur en a dit. */
    public final Deck deck;
    public final Link link;

    public Studio(Platform game) {
        this.game = game;
        settings = Settings.load(game.folder().resolve("reglages.json"));
        library = new Library(game.folder());
        director = new Director(game, settings, library);
        moments = new Moments(game, settings);
        deck = new Deck(game.folder().resolve("tri"), System.currentTimeMillis());
        link = new Link(this, ObsFile.folder());
        link.update();
    }

    /** À chaque tick, dans un monde ou un replay. */
    public void tick() {
        moments.tick();
        link.tick();
    }

    /** Le préréglage qui a fait ce plan, ou {@code null} s'il a été changé ou effacé depuis. */
    public String plan(Card c) {
        return settings.plans.stream().filter(p -> uses(c, p)).map(p -> p.id).findFirst().orElse(null);
    }

    /** « Orbite », ou « Orbite de jour ». */
    private boolean uses(Card c, Plan p) {
        String title = moments.title(p), angle = c.angle();
        return angle.equals(title) || angle.equals(title + " " + game.text("brollstudio.plan.day"));
    }

    /** Un autre angle pour ce moment : celui que le joueur garde le plus, parmi ceux qu'il n'a pas encore vus. @return {@code null} s'il n'y en a plus */
    public String angle(Deck.Item i) {
        if (i == null || i.card().angle().isEmpty()) return null;
        List<Card> seen = i.pile().siblings(i.card());
        Plan now = settings.plan(plan(i.card()));
        return settings.plans.stream().filter(p -> p.suits(now)).filter(p -> seen.stream().noneMatch(c -> uses(c, p) || c.tried.contains(p.id)))
                .max(Comparator.comparingDouble(p -> deck.liking(moments.title(p)))).map(p -> p.id).orElse(null);
    }

    public void saveSettings() {
        settings.save(game.folder().resolve("reglages.json"));
    }

    public void film(List<Shot> shots, boolean record) {
        director.start(List.copyOf(shots), record, () -> {});
    }

    public void recordTake(String role) {
        director.startTake(role);
    }
}
