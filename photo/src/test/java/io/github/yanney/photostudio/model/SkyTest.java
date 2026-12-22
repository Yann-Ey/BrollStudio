package io.github.yanney.photostudio.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkyTest {
    @Test
    void theDayChoosesTheMoon() {
        PhotoScene s = new PhotoScene();
        assertEquals(50_500, s.time(50_500));
        s.hour = 6000;
        assertEquals(54_000, s.time(50_500));
        s.moon = 5;
        assertEquals(5 * 24000 + 6000, s.time(50_500));
        s.hour = -1;
        assertEquals(5 * 24000 + 2500, s.time(50_500));
    }

    @Test
    void theSunIsTurnedWhereverAShaderComputesIt() {
        String source = "#version 130\n#extension GL_ARB_x : enable\nvoid main() {\n  vec3 s = normalize((gbufferModelView * vec4(vec3(-sin(ang), cos(ang) * vec2(cos(p * 0.01), -sin(p * 0.01))) * 2000.0, 1.0)).xyz);\n}\n";
        String out = SunCode.turn(source);
        assertTrue(out.contains("#extension GL_ARB_x : enable\nuniform vec2 photostudioSun;"), out);
        assertTrue(out.contains(" * vec3(-sin(ang), cos(ang) * vec2(cos(p * 0.01), -sin(p * 0.01)))) * 2000.0, 1.0)).xyz);"), out);
        assertEquals(out.chars().filter(c -> c == '(').count(), out.chars().filter(c -> c == ')').count());
    }

    @Test
    void otherProgramsStayTheSame() {
        String source = "#version 120\nvec3 v = vec3(-sin(a), cos(b) * 2.0, 0.0);";
        assertSame(source, SunCode.turn(source));
        String cut = "vec3(-sin(a), cos(a) * vec2(1.0";
        assertSame(cut, SunCode.turn(cut));
    }
}
