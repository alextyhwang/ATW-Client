package com.atw.fast.crowd;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CopyShaderTest {
    private static final String ITEM = "#version 330\nlayout(location = 0) in vec3 Position;\nlayout(location = 1) in vec4 Color;\nlayout(location = 3) in ivec2 UV1;\nlayout(location = 4) in ivec2 UV2;\n"
            + "layout(location = 6) in vec3 Normal;\nvoid main() { gl_Position = vec4(Position, 1.0) + Color * Normal.x; }\n";

    @Test
    void theShaderStaysAndOnlyWhatItReadsIsNew() {
        String ours = CopyShader.around(ITEM);
        assertTrue(ours.contains("layout(location = 0) in vec3 AtwOwnPosition;"));
        assertTrue(ours.contains("#define UV2 max(AtwOwnUV2, AtwLight)"));
        assertTrue(ours.contains("#define Color AtwOwnColor"));
        assertFalse(ours.contains("AtwColor;"));
        assertTrue(ours.endsWith("void main() { gl_Position = vec4(Position, 1.0) + Color * Normal.x; }\n"));
        assertTrue(ours.indexOf("in ivec2 AtwLight;") < ours.indexOf("#define UV2"));
    }

    @Test
    void anOutlineTakesItsColorFromTheCopy() {
        String ours = CopyShader.around("in vec3 Position;\nin vec4 Color;\nin vec2 UV0;\nvoid main() { }\n");
        assertTrue(ours.contains("#define Color AtwColor"));
        assertTrue(ours.contains("in vec4 AtwColor;"));
        assertFalse(ours.contains("AtwLight"));
    }

    @Test
    void somebodyElsesWayOfWritingStaysWithTheGame() {
        assertNull(CopyShader.around("in vec3 a_Position;\nvoid main() { }"));
        assertNull(CopyShader.around("in vec3 Position;\nvoid main(void) { }"));
    }
}
