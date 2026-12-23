package io.github.yanney.brollstudio.film;

import io.github.yanney.brollstudio.actor.Costume;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class InsideTest {
    @TempDir
    Path folder;

    @Test
    void aNameStaysInItsFolder() {
        assertEquals(folder.resolve("a").resolve("b.png"), Inside.of(folder, "a/b.png"));
        assertEquals(folder.resolve("b.png"), Inside.of(folder, "a/../b.png"));
        for (String out : new String[] {"../b.png", "a/../../b.png", folder.resolveSibling("b.png").toString(), "", ".", "a/.."}) assertNull(Inside.of(folder, out), out);
    }

    /** Un caractère nul est refusé partout ; Windows refuse aussi « ? », « * » et les guillemets. */
    @Test
    void anImpossibleNameIsNoFile() {
        assertNull(Inside.of(folder, "qui\0.png"));
        assertEquals(new Costume("Qui\0?", null), Costume.parse("Qui\0?", folder));
        for (String typed : new String[] {"Qui ?", "*", "\"", "<Yann>", "a|b", "Yann skin=?", "Yann skin=../skins/x"}) assertNull(Costume.parse(typed, folder).file(), typed);
    }

    @Test
    void aSkinIsFoundByItsName() throws Exception {
        Path skin = Files.writeString(Files.createDirectories(Costume.folder(folder)).resolve("Rouge.png"), "");
        assertEquals(new Costume("Rouge", skin), Costume.parse("Rouge", folder));
        assertEquals(new Costume("Yann", skin), Costume.parse("Yann skin=Rouge.png", folder));
    }
}
