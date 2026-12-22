package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemTextTest {
    private static final String NAMED = "diamond_sword[custom_name='\"L, [épée]\"',minecraft:enchantments={levels:{sharpness:5,looting:3}},unbreakable={}]";

    @Test
    void readsEachPieceOfData() {
        ItemText t = new ItemText(NAMED);
        assertEquals("diamond_sword", t.id());
        assertEquals("'\"L, [épée]\"'", t.get("custom_name"));
        assertEquals("{levels:{sharpness:5,looting:3}}", t.get("enchantments"));
        assertEquals("{}", t.get("unbreakable"));
        assertEquals("", t.get("trim"));
    }

    @Test
    void changesOnePieceAndKeepsTheOthers() {
        ItemText t = new ItemText(NAMED).with("enchantment_glint_override", "true").with("unbreakable", "");
        assertEquals("diamond_sword[custom_name='\"L, [épée]\"',enchantments={levels:{sharpness:5,looting:3}},enchantment_glint_override=true]", t.toString());
    }

    @Test
    void anItemWithoutDataHasNoBrackets() {
        assertEquals("stick", new ItemText(" stick ").with("a", "1").with("a", "").toString());
        assertEquals("stick", new ItemText("stick[]").toString());
        assertEquals("", new ItemText("").toString());
    }

    @Test
    void halfTypedTextIsNotLost() {
        assertEquals("stick[custom_name='a, b]", new ItemText("stick[custom_name='a, b").toString());
        assertEquals("stick[dama]", new ItemText("stick[dama]").toString());
        assertEquals("stick[!food,a=1]", new ItemText("stick[!food,a=1]").toString());
    }

    @Test
    void sharedWordsAreRemoved() {
        List<String> fr = List.of("Ornement d'armure sentinelle", "Ornement d'armure côtière", "Ornement d'armure des marées");
        assertEquals("Sentinelle", Names.bare(fr.get(0), fr));
        assertEquals("Des marées", Names.bare(fr.get(2), fr));
        List<String> en = List.of("Sentry Armor Trim", "Coast Armor Trim");
        assertEquals("Coast", Names.bare(en.get(1), en));
        assertEquals("Quartz", Names.bare("Quartz", List.of("Quartz", "Or")));
    }

    @Test
    void aGroupFollowsTheNewLooks() {
        Figure one = new Figure(), other = new Figure();
        other.opacity = .3f;
        Figure before = one.snapshot();
        one.hurt = true;
        one.cape = "rouge.png";
        one.capeLift = .5f;
        other.follow(before, one);
        assertTrue(other.hurt);
        assertEquals("rouge.png", other.cape);
        assertEquals(.5f, other.capeLift);
        assertEquals(.3f, other.opacity);
        assertFalse(before.hurt);
    }

    @Test
    void oldScenesKeepTheirLooks() {
        PhotoScene s = PhotoScene.fromJson("{\"figures\":[{\"id\":1,\"role\":\"player:\",\"cape\":null}]}");
        assertEquals(1, s.figures.getFirst().opacity);
        assertEquals(1, s.figures.getFirst().draw);
        assertEquals("", s.figures.getFirst().cape);
    }
}
