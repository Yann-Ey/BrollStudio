package io.github.yanney.brollstudio.link;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.yanney.brollstudio.moment.Plan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RpcTest {
    private final Rpc rpc = new Rpc(Map.of(
            "dire", new Rpc.Tool("dire", "", new JsonObject(), true, a -> List.of(a.get("mot").getAsString(), new byte[] {1, 2})),
            "non", new Rpc.Tool("non", "", new JsonObject(), true, a -> {
                throw new Rpc.Refused("impossible");
            })), "1", "guide");

    private JsonObject ask(String body) {
        return JsonParser.parseString(rpc.answer(body)).getAsJsonObject();
    }

    @Test
    void handshake() {
        JsonObject r = ask("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\"}}").getAsJsonObject("result");
        assertEquals("2025-06-18", r.get("protocolVersion").getAsString());
        assertTrue(r.getAsJsonObject("capabilities").has("tools"));
        assertEquals("2025-11-25", ask("{\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2099-01-01\"}}").getAsJsonObject("result").get("protocolVersion").getAsString());
        assertNull(rpc.answer("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
        // Un client plus récent essaie d'abord ceci, puis revient à la poignée de main.
        assertEquals(-32601, ask("{\"id\":\"a\",\"method\":\"server/discover\"}").getAsJsonObject("error").get("code").getAsInt());
    }

    @Test
    void toolsAnswerAndRefuse() {
        JsonObject r = ask("{\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"dire\",\"arguments\":{\"mot\":\"été\"}}}").getAsJsonObject("result");
        assertFalse(r.get("isError").getAsBoolean());
        assertEquals("été", r.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString());
        assertEquals("AQI=", r.getAsJsonArray("content").get(1).getAsJsonObject().get("data").getAsString());
        for (String tool : List.of("non", "dire")) {
            assertTrue(ask("{\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"" + tool + "\"}}").getAsJsonObject("result").get("isError").getAsBoolean());
        }
        assertTrue(ask("{\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"rien\"}}").has("error"));
        assertTrue(ask("n'importe quoi").has("error"));
        assertTrue(ask("[]").has("error"));
    }

    @Test
    void planValuesAreBounded() throws Exception {
        Plan p = Tools.adjust(Plan.original("push"), JsonParser.parseString("{\"fov\":900,\"distance\":-3,\"mouvement\":\"ORBIT\"}").getAsJsonObject());
        assertEquals(110, p.fov);
        assertEquals(.4, p.distanceEnd);
        assertEquals(Plan.Move.ORBIT, p.move);
        assertThrows(Rpc.Refused.class, () -> Tools.adjust(Plan.original("push"), JsonParser.parseString("{\"mouvement\":\"VOL\"}").getAsJsonObject()));
    }

    @Test
    void videosNeverOverwriteNorEscape(@TempDir Path folder) throws IOException {
        Path a = Tools.file(folder, "../Shiny : Pîkachu · Orbite", List.of());
        assertEquals(folder.resolve("Shiny Pikachu Orbite.mp4"), a);
        assertEquals(folder.resolve("Shiny Pikachu Orbite 2.mp4"), Tools.file(folder, "Shiny : Pikachu · Orbite", List.of(a)));
        Files.createFile(a);
        assertEquals(folder.resolve("Shiny Pikachu Orbite 2.mp4"), Tools.file(folder, "Shiny : Pikachu · Orbite", List.of()));
    }

    @Test
    void picturesAreSmall() throws IOException {
        byte[] jpeg = Tools.jpeg(new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB));
        assertEquals(640, javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(jpeg)).getWidth());
    }
}
