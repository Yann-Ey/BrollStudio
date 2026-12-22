package io.github.yanney.brollstudio.link;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.List;
import java.util.Map;

/**
 * Le protocole MCP, sans le réseau : une question JSON-RPC, une réponse. On parle les versions avec poignée de main ; les
 * clients plus récents y reviennent d'eux-mêmes quand {@code server/discover} n'existe pas.
 */
final class Rpc {
    private static final List<String> VERSIONS = List.of("2025-11-25", "2025-06-18", "2025-03-26");

    /** @param input schéma JSON des paramètres */
    record Tool(String name, String description, JsonObject input, boolean readOnly, Action action) {}

    interface Action {
        /** @return du texte ({@link String}), une image JPEG ({@code byte[]}), ou une liste des deux */
        List<Object> run(JsonObject args) throws Exception;
    }

    /** Une demande impossible, expliquée à Claude avec les mots qui l'aideront à corriger. */
    static final class Refused extends Exception {
        Refused(String why) {
            super(why);
        }
    }

    private final Map<String, Tool> tools;
    private final String version, guide;

    Rpc(Map<String, Tool> tools, String version, String guide) {
        this.tools = tools;
        this.version = version;
        this.guide = guide;
    }

    /** @return {@code null} si le message n'attend pas de réponse */
    String answer(String body) {
        JsonElement id = JsonNull.INSTANCE;
        try {
            JsonElement e = JsonParser.parseString(body);
            if (!e.isJsonObject()) return error(id, -32600, "Un seul message JSON-RPC à la fois");
            JsonObject message = e.getAsJsonObject();
            if (!message.has("method") || message.get("id") == null) return null;
            id = message.get("id");
            JsonObject params = message.has("params") && message.get("params").isJsonObject() ? message.getAsJsonObject("params") : new JsonObject();
            String method = message.get("method").getAsString();
            return switch (method) {
                case "initialize" -> result(id, hello(params));
                case "ping" -> result(id, new JsonObject());
                case "tools/list" -> result(id, list());
                case "tools/call" -> call(id, params);
                default -> error(id, -32601, "Méthode inconnue : " + method);
            };
        } catch (JsonParseException | IllegalStateException | UnsupportedOperationException | ClassCastException e) {
            return error(id, id.isJsonNull() ? -32700 : -32600, "Message illisible");
        }
    }

    private JsonObject hello(JsonObject params) {
        String asked = params.has("protocolVersion") ? params.get("protocolVersion").getAsString() : "";
        JsonObject r = new JsonObject(), can = new JsonObject(), me = new JsonObject();
        r.addProperty("protocolVersion", VERSIONS.contains(asked) ? asked : VERSIONS.getFirst());
        can.add("tools", new JsonObject());
        r.add("capabilities", can);
        me.addProperty("name", "broll-studio");
        me.addProperty("version", version);
        r.add("serverInfo", me);
        r.addProperty("instructions", guide);
        return r;
    }

    private JsonObject list() {
        JsonArray all = new JsonArray();
        for (Tool t : tools.values()) {
            JsonObject o = new JsonObject(), notes = new JsonObject();
            o.addProperty("name", t.name);
            o.addProperty("description", t.description);
            o.add("inputSchema", t.input);
            notes.addProperty("readOnlyHint", t.readOnly);
            o.add("annotations", notes);
            all.add(o);
        }
        JsonObject r = new JsonObject();
        r.add("tools", all);
        return r;
    }

    private String call(JsonElement id, JsonObject params) {
        Tool t = params.has("name") ? tools.get(params.get("name").getAsString()) : null;
        if (t == null) return error(id, -32602, "Outil inconnu");
        JsonArray content = new JsonArray();
        boolean failed = false;
        try {
            JsonElement args = params.get("arguments");
            for (Object part : t.action.run(args != null && args.isJsonObject() ? args.getAsJsonObject() : new JsonObject())) content.add(part(part));
        } catch (Refused e) {
            failed = true;
            content.add(part(e.getMessage()));
        } catch (Exception | LinkageError e) {
            failed = true;
            System.getLogger("brollstudio").log(System.Logger.Level.WARNING, "Demande de Claude impossible : " + t.name, e);
            content.add(part("Erreur dans le mod : " + e));
        }
        JsonObject r = new JsonObject();
        r.add("content", content);
        r.addProperty("isError", failed);
        return result(id, r);
    }

    private static JsonObject part(Object value) {
        JsonObject o = new JsonObject();
        if (value instanceof byte[] image) {
            o.addProperty("type", "image");
            o.addProperty("data", java.util.Base64.getEncoder().encodeToString(image));
            o.addProperty("mimeType", "image/jpeg");
        } else {
            o.addProperty("type", "text");
            o.addProperty("text", String.valueOf(value));
        }
        return o;
    }

    private static String result(JsonElement id, JsonObject result) {
        return reply(id, "result", result);
    }

    static String error(JsonElement id, int code, String message) {
        JsonObject e = new JsonObject();
        e.addProperty("code", code);
        e.addProperty("message", message);
        return reply(id, "error", e);
    }

    private static String reply(JsonElement id, String key, JsonObject value) {
        JsonObject o = new JsonObject();
        o.addProperty("jsonrpc", "2.0");
        o.add("id", id);
        o.add(key, value);
        return o.toString();
    }
}
