package com.atw.renderboost.frame;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MotionBlurTest {
    private static final String PLAIN = "#version 120\nuniform sampler2D now;\nvoid main() {\n    gl_FragColor = texture2D(now, vec2(0.0));\n}\n";

    @Test void keepsTheShaderAndAddsASecondOutput() {
        String more = MotionBlur.wrap(PLAIN);
        assertTrue(more.startsWith("#version 120\n"));
        assertTrue(more.contains(PLAIN.substring(PLAIN.indexOf('\n') + 1)));
        assertTrue(more.contains("gl_FragData[0] = atwColor; gl_FragData[1] = atwColor;"));
    }

    @Test void leavesWhatItDoesNotKnow() {
        assertNull(MotionBlur.wrap("void main() { gl_FragColor = vec4(1.0); }"));
        assertNull(MotionBlur.wrap("#version 330\nout vec4 color;\nvoid main() { color = vec4(1.0); }"));
        assertNull(MotionBlur.wrap("#version 120\nvoid main() { gl_FragData[0] = vec4(1.0); }"));
    }
}
