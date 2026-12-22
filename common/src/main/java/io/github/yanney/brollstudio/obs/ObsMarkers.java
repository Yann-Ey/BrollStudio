package io.github.yanney.brollstudio.obs;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

/** Appuie sur la touche « temps fort » de l'outil OBS, par le serveur WebSocket d'OBS (sur cet ordinateur seulement). */
public final class ObsMarkers {
    public static final String HOTKEY = "temps_forts.moment";

    private ObsMarkers() {}

    /** Une connexion courte par marqueur : rien à surveiller si OBS se ferme. @param result clé de traduction */
    public static void mark(int port, String password, Consumer<String> result) {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        client.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(2))
                .buildAsync(URI.create("ws://127.0.0.1:" + port), new Session(password, result))
                .whenComplete((ws, error) -> {
                    if (error != null) result.accept("brollstudio.obs.absent");
                });
    }

    static String answer(String password, String salt, String challenge) {
        return hash(hash(password + salt) + challenge);
    }

    private static String hash(String s) {
        try {
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Session implements WebSocket.Listener {
        private final String password;
        private final Consumer<String> result;
        private final StringBuilder text = new StringBuilder();
        private boolean answered;

        Session(String password, Consumer<String> result) {
            this.password = password;
            this.result = result;
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            text.append(data);
            if (last) {
                JsonObject message = JsonParser.parseString(text.toString()).getAsJsonObject();
                text.setLength(0);
                handle(ws, message.get("op").getAsInt(), message.getAsJsonObject("d"));
            }
            ws.request(1);
            return null;
        }

        private void handle(WebSocket ws, int op, JsonObject d) {
            JsonObject reply = new JsonObject();
            switch (op) {
                case 0 -> {
                    reply.addProperty("rpcVersion", 1);
                    reply.addProperty("eventSubscriptions", 0);
                    if (d.has("authentication")) {
                        JsonObject auth = d.getAsJsonObject("authentication");
                        reply.addProperty("authentication", answer(password, auth.get("salt").getAsString(), auth.get("challenge").getAsString()));
                    }
                    send(ws, 1, reply);
                }
                case 2 -> {
                    JsonObject data = new JsonObject();
                    data.addProperty("hotkeyName", HOTKEY);
                    reply.addProperty("requestType", "TriggerHotkeyByName");
                    reply.addProperty("requestId", "mark");
                    reply.add("requestData", data);
                    send(ws, 6, reply);
                }
                case 7 -> {
                    done(d.getAsJsonObject("requestStatus").get("result").getAsBoolean() ? "brollstudio.obs.marked" : "brollstudio.obs.no_script");
                    ws.sendClose(WebSocket.NORMAL_CLOSURE, "");
                }
                default -> {}
            }
        }

        private static void send(WebSocket ws, int op, JsonObject d) {
            JsonObject m = new JsonObject();
            m.addProperty("op", op);
            m.add("d", d);
            ws.sendText(m.toString(), true);
        }

        private void done(String key) {
            if (answered) return;
            answered = true;
            result.accept(key);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            // 4009 : mauvais mot de passe.
            done(code == 4009 ? "brollstudio.obs.password" : "brollstudio.obs.absent");
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            done("brollstudio.obs.absent");
        }
    }
}
