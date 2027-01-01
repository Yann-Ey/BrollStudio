package io.github.yanney.brollstudio.moment;

import com.google.gson.Gson;
import io.github.yanney.brollstudio.math.Vec;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoundTest {
    private static final Map<?, ?> FR = new Gson().fromJson(new InputStreamReader(RoundTest.class.getResourceAsStream("/assets/brollstudio/lang/fr_fr.json"), StandardCharsets.UTF_8), Map.class);

    private static String text(String key, Object... args) {
        if (key.equals("announcement.role.stupid_express.arsonist")) return "Arsonist!";
        if (key.equals("death_reason.stupid_express.singed")) return "being singed.";
        Object found = FR.get(key);
        return found == null ? key : String.format(found.toString(), args);
    }

    private final Map<String, Round.Guest> train = new LinkedHashMap<>();
    private final Round round = new Round(id("Moi"), RoundTest::text);
    private final List<String> told = new ArrayList<>();

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }

    private void guest(String name, String role, Round.Side side, double x) {
        train.put(name, new Round.Guest(id(name), name, role, side, true, new Vec(x, 0, 0), false, false));
    }

    private void change(String name, boolean alive, boolean paid) {
        Round.Guest g = train.get(name);
        train.put(name, new Round.Guest(g.id(), name, g.role(), g.side(), alive, g.at(), paid, false));
    }

    private void ticks(int n, boolean active, String winners) {
        for (int i = 0; i < n; i++) for (Round.News one : round.tick(active, List.copyOf(train.values()), winners)) told.add(one.kind() + " " + one.name());
    }

    private void board() {
        guest("Moi", "wathe:civilian", Round.Side.INNOCENT, 0);
        guest("Al", "wathe:vigilante", Round.Side.INNOCENT, 30);
        guest("Bob", "wathe:killer", Round.Side.KILLER, 2);
        guest("Cy", "stupid_express:arsonist", Round.Side.ALONE, 60);
        guest("Di", "wathe:civilian", Round.Side.INNOCENT, 1);
        ticks(Round.SETTLE + 1, true, null);
    }

    @Test
    void everyRoleIsToldAtTheStart() {
        board();
        assertEquals(List.of("ROUND Manche 1, vous : civil · Bob (tueur), Cy (Arsonist), Al (vigile), Di (civil)"), told);
        assertTrue(round.secret());
    }

    /** Invité chez quelqu'un d'autre : rien ne dit qui a frappé, sauf le bruit de la lame et le seul tueur assez près. */
    @Test
    void aGuestGuessesOnlyWhatIsSure() {
        board();
        told.clear();
        change("Di", false, false);
        ticks(1, true, null);
        round.noise(Round.KNIFE, new Vec(1, 1, 0));
        ticks(20, true, null);
        assertEquals(List.of("KILL Mort de Di (civil), couteau, par Bob (tueur)"), told);
        told.clear();
        // Loin de tout : seulement le nom.
        change("Cy", false, false);
        ticks(20, true, null);
        assertEquals(List.of("KILL Mort de Cy (Arsonist)"), told);
    }

    @Test
    void theHostKnowsEverything() {
        board();
        told.clear();
        round.blow(id("Al"), id("Cy"), "stupid_express:singed");
        round.blow(id("Bob"), id("Moi"), Round.GUN);
        round.noise(Round.GUN, new Vec(0, 1.6, 0));
        change("Al", false, false);
        change("Bob", false, false);
        ticks(40, true, null);
        round.blow(id("Moi"), id("Cy"), Round.GAME + "poison");
        change("Moi", false, false);
        ticks(40, true, null);
        assertEquals(List.of("KILL Mort de Al (vigile), being singed, par Cy (Arsonist)", "MURDER Kill : Bob (tueur), balle",
                "VICTIM Votre mort, poison, par Cy (Arsonist)"), told);
    }

    /** Un coup paré : le serveur l'annonce, mais personne ne meurt. */
    @Test
    void aBlockedBlowIsNotADeath() {
        board();
        told.clear();
        round.blow(id("Al"), id("Bob"), Round.KNIFE);
        ticks(100, true, null);
        change("Al", false, false);
        ticks(20, true, null);
        assertEquals(List.of("KILL Mort de Al (vigile)"), told);
    }

    @Test
    void theLastDeathComesBeforeTheEnd() {
        board();
        told.clear();
        change("Bob", false, false);
        ticks(1, true, null);
        ticks(15, false, "les passagers gagnent");
        assertEquals(List.of("KILL Mort de Bob (tueur)", "ROUND Fin de la manche 1 : les passagers gagnent · survivants : Moi (civil), Al (vigile), Cy (Arsonist), Di (civil)"), told);
        assertFalse(round.secret());
        told.clear();
        // Les rôles s'effacent, puis une autre manche commence.
        train.clear();
        ticks(5, false, null);
        board();
        assertTrue(told.getFirst().startsWith("ROUND Manche 2, vous : civil"), told.toString());
    }

    /** Le résumé se range par heure : à égalité, la fin doit venir après la mort qui l'a provoquée. */
    @Test
    void theEndIsNotOlderThanTheLastDeath() {
        board();
        List<Round.News> all = new ArrayList<>();
        change("Bob", false, false);
        for (int i = 0; i < 15; i++) all.addAll(round.tick(i > 0 ? false : true, List.copyOf(train.values()), null));
        change("Di", false, false);
        assertEquals(List.of(Kind.KILL, Kind.ROUND), all.stream().map(Round.News::kind).toList());
    }

    @Test
    void shotsBodiesAndReturns() {
        board();
        told.clear();
        round.noise(Round.GUN, new Vec(30, 1.6, 0));
        ticks(40, true, null);
        change("Cy", false, false);
        ticks(100, true, null);
        round.body(id("Cy"));
        round.body(id("Cy"));
        round.body(id("Al"));
        round.blackout();
        round.blackout();
        change("Cy", true, false);
        ticks(10, true, null);
        assertEquals(List.of("ACTION Coup de feu de Al (vigile)", "KILL Mort de Cy (Arsonist)", "BODY Corps de Cy trouvé", "BODY Faux corps de Al trouvé", "ACTION Coupure de courant",
                "ACTION Cy (Arsonist) revient à la vie"), told);
    }

    @Test
    void leavingEndsTheSecret() {
        board();
        told.clear();
        change("Di", false, false);
        ticks(1, true, null);
        for (Round.News n : round.leave()) told.add(n.kind() + " " + n.name());
        assertEquals(List.of("KILL Mort de Di (civil)"), told);
        assertFalse(round.secret());
    }

    @Test
    void someoneWinsAlone() {
        assertEquals("victoire : Arsonist", Round.winners(RoundTest::text, null, "stupid_express:arsonist"));
        assertEquals("les tueurs gagnent", Round.winners(RoundTest::text, "KILLERS", null));
        assertEquals(null, Round.winners(RoundTest::text, "NONE", null));
    }
}
