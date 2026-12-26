package io.github.yanney.brollstudio.link;

import com.google.gson.JsonNull;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.yanney.brollstudio.Studio;
import io.github.yanney.brollstudio.montage.Premiere;
import io.github.yanney.brollstudio.recap.Recaps;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * La porte d'entrée de Claude : un petit serveur MCP qui n'écoute que sur cet ordinateur, demande une clé, et n'existe que
 * si le joueur l'a allumé dans les réglages.
 */
public final class Link {
    static final int PORT = 47815;
    private static final int LIMIT = 1 << 20;

    private final Studio studio;
    private final Path folder;
    private final Premiere premiere;
    private final Tools tools;
    private final Rounds rounds;
    /** Les parties enregistrées, leur résumé, et ce qu'il faut vérifier avant de tourner. */
    public final Recaps recaps;
    private final Map<Path, UUID> ids = new HashMap<>();
    private int clock;
    private HttpServer server;
    private ExecutorService worker;
    private byte[] key;

    /** @param folder dossier commun à tous les profils : Claude n'est branché qu'une fois */
    public Link(Studio studio, Path folder) {
        this.studio = studio;
        this.folder = folder;
        premiere = new Premiere(folder, () -> studio.game.onGameThread(() -> studio.game.toast("brollstudio.premiere.done")));
        tools = new Tools(studio, premiere);
        rounds = new Rounds(studio, tools);
        recaps = new Recaps(studio, folder, this::replays, Replays::installed, premiere::again);
    }

    /** Lu hors du fil du jeu. L'identifiant est dans le fichier : on ne le relit pas à chaque fois. */
    private Map<UUID, Path> replays() {
        Map<UUID, Path> all = new HashMap<>();
        if (!Replays.installed()) return all;
        try {
            for (Path f : Replays.all()) {
                UUID id = ids.computeIfAbsent(f, Replays::id);
                if (id != null) all.put(id, f);
            }
        } catch (ReflectiveOperationException | IOException e) {
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Replays illisibles", e);
        }
        return all;
    }

    /** À chaque tick, même dans les menus. */
    public void always() {
        rounds.tick(System.currentTimeMillis());
        tools.rest();
        if (clock++ % 100 != 0 || tools.busy()) return;
        premiere.watch();
        recaps.watch(!studio.game.playing());
    }

    /** À chaque tick, dans un monde ou un replay : suit le réglage et fait avancer les exports. */
    public void tick() {
        tools.tick();
    }

    /** Allume ou éteint selon le réglage. @return faux si une autre partie ouverte tient déjà la place */
    public boolean update() {
        if (studio.settings.link == (server != null)) return true;
        if (!studio.settings.link) {
            stop();
            return true;
        }
        try {
            key = key().getBytes(StandardCharsets.UTF_8);
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 8);
            // Une demande à la fois : deux plans ne se disputent jamais la caméra.
            worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("brollstudio-claude").factory());
            server.setExecutor(worker);
            Rpc rpc = new Rpc(tools.all(), studio.game.version(), Tools.GUIDE);
            server.createContext("/mcp", x -> handle(rpc, x));
            server.start();
            return true;
        } catch (IOException e) {
            stop();
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Connexion Claude impossible, le port " + PORT + " est peut-être pris par une autre partie", e);
            return false;
        }
    }

    public void stop() {
        if (server != null) server.stop(0);
        if (worker != null) worker.shutdownNow();
        server = null;
        worker = null;
    }

    /** Nombre de plans du replay ouvert, et leur durée en secondes. */
    public int[] everything() {
        return tools.everything();
    }

    public void exportAll() {
        tools.exportAll();
    }

    /** Prépare le tri des parties qui ne le sont pas encore. @param one une seule, ou {@code null} pour toutes */
    public void prepare(UUID one) {
        rounds.ask(Rounds.Work.REELS, one);
    }

    /** Un autre angle a été demandé pendant le tri. */
    public void wished() {
        rounds.again();
    }

    /** Sort en 4K les « oui » du tri. */
    public void finish() {
        rounds.ask(Rounds.Work.FINALS, null);
    }

    /** Les plans du replay ouvert ont changé : ils seront préparés de nouveau. */
    public void stale() {
        var p = studio.deck.find(studio.moments.replayId());
        if (p == null) return;
        p.ready = false;
        p.save();
    }

    /** Une de ces demandes attend le menu principal ou la fin de ce qui est en cours. */
    public boolean asked() {
        return rounds.asked();
    }

    /** Le joueur se sert du menu : rien ne part tout seul pendant ce temps. */
    public void awake() {
        rounds.awake();
    }

    /** À chaque image du monde, une fois dessinée. */
    public void frame() {
        tools.frame();
    }

    /** « 1 min 05 ». */
    public static String time(long milliseconds) {
        return Rounds.time(milliseconds);
    }

    public boolean on() {
        return server != null;
    }

    /** La clé, créée une fois, avec le mode d'emploi à côté. */
    private String key() throws IOException {
        Path file = folder.resolve("cle-claude.txt");
        if (Files.exists(file)) {
            String k = Files.readString(file).strip();
            if (k.length() >= 32) return k;
        }
        byte[] random = new byte[24];
        new SecureRandom().nextBytes(random);
        String k = HexFormat.of().formatHex(random);
        Files.createDirectories(folder);
        Files.writeString(file, k);
        Files.writeString(folder.resolve("claude.txt"), "À taper une seule fois dans un terminal pour brancher Claude Code :\n\nclaude mcp add --transport http --scope user broll-studio http://127.0.0.1:"
                + PORT + "/mcp --header \"Authorization: Bearer " + k + "\"\n\nLe jeu doit être ouvert, avec « Connexion Claude » allumée dans Réglages.\nCette clé donne accès au mod : ne la partagez pas.\n");
        return k;
    }

    private void handle(Rpc rpc, HttpExchange x) throws IOException {
        try (x) {
            String host = String.valueOf(x.getRequestHeaders().getFirst("Host"));
            // Une page web ouverte dans le navigateur peut viser cet ordinateur : elle annonce toujours son origine.
            if (x.getRequestHeaders().containsKey("Origin") || !host.equals("127.0.0.1:" + PORT) && !host.equals("localhost:" + PORT)) {
                x.sendResponseHeaders(403, -1);
                return;
            }
            String given = String.valueOf(x.getRequestHeaders().getFirst("Authorization"));
            if (!given.startsWith("Bearer ") || !MessageDigest.isEqual(given.substring(7).getBytes(StandardCharsets.UTF_8), key)) {
                x.sendResponseHeaders(401, -1);
                return;
            }
            if (!x.getRequestMethod().equals("POST")) {
                x.sendResponseHeaders(405, -1);
                return;
            }
            byte[] body;
            try (InputStream in = x.getRequestBody()) {
                body = in.readNBytes(LIMIT + 1);
            }
            if (body.length > LIMIT) {
                x.sendResponseHeaders(413, -1);
                return;
            }
            String answer;
            try {
                answer = rpc.answer(new String(body, StandardCharsets.UTF_8));
            } catch (RuntimeException e) {
                answer = Rpc.error(JsonNull.INSTANCE, -32603, "Erreur dans le mod");
            }
            if (answer == null) {
                x.sendResponseHeaders(202, -1);
                return;
            }
            byte[] out = answer.getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().set("Content-Type", "application/json");
            x.sendResponseHeaders(200, out.length);
            x.getResponseBody().write(out);
        }
    }
}
