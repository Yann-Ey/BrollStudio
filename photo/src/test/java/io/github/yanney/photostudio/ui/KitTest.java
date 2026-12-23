package io.github.yanney.photostudio.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KitTest {
    private final Kit k = new Kit();
    private String text = "snorlax";

    /** Une image du menu, avec ce champ pour seul contenu. */
    private void draw() {
        k.begin(new EditorWalkTest.Blank(), 0, 0);
        text = k.field("role", text, "", 10, 10, 100, 12);
        k.end();
    }

    private void click(int button) {
        k.click(20, 15, button);
        draw();
    }

    @Test
    void aFieldKeepsItsTextUntilAllOfItIsChosen() {
        assertFalse(k.whole(), "aucun champ n'est ouvert");
        click(0);
        k.type("y");
        draw();
        assertEquals("snorlaxy", text);
        k.backspace();
        draw();
        assertEquals("snorlax", text);

        assertTrue(k.whole());
        k.type("m");
        k.type("ew");
        draw();
        assertEquals("mew", text, "la première lettre remplace tout, les suivantes s'ajoutent");

        k.whole();
        k.backspace();
        draw();
        assertEquals("", text);
        k.backspace();
        k.type("abo");
        draw();
        assertEquals("abo", text);
    }

    @Test
    void aSecondClickChoosesEverything() {
        click(0);
        click(0);
        k.type("7");
        draw();
        assertEquals("7", text);

        click(0);
        click(0);
        k.type("8");
        draw();
        assertEquals("78", text, "le troisième clic rend le curseur");

        click(1);
        assertEquals("", text, "un clic droit vide le champ");
    }

    @Test
    void leavingAFieldForgetsTheChoice() {
        click(0);
        k.whole();
        k.blur();
        k.focus("role", "abra");
        k.type("s");
        draw();
        assertEquals("abras", text);
    }
}
