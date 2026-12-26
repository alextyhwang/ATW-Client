package com.atw.fast.crowd;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CopyShaderTest {
    private static final String ITEM = "#version 330\nlayout(location = 0) in vec3 Position;\nlayout(location = 1) in vec4 Color;\nlayout(location = 3) in ivec2 UV1;\nlayout(location = 4) in ivec2 UV2;\n"
            + "layout(location = 6) in vec3 Normal;\nvoid main() { gl_Position = vec4(Position, 1.0) + Color * Normal.x; }\n";

    /** The game finds a corner's numbers by the names of the attributes, so those stay. */
    @Test
    void theShaderStaysAndOnlyWhatItReadsIsNew() {
        String ours = CopyShader.around(ITEM);
        int main = ITEM.indexOf("void main()");
        assertTrue(ours.startsWith(ITEM.substring(0, main)));
        assertTrue(ours.endsWith(ITEM.substring(main)));
        assertTrue(ours.indexOf("vec4(Position, 1.0); return") < ours.indexOf("#define Position"));
        assertTrue(ours.contains("return max(UV2, AtwLight); }\n#define UV2 atwLight()"));
        assertTrue(ours.contains("#define UV1 AtwOverlay"));
        assertFalse(ours.contains("AtwColor"));
    }

    @Test
    void anOutlineTakesItsColorFromTheCopy() {
        String ours = CopyShader.around("in vec3 Position;\nin vec4 Color;\nin vec2 UV0;\nvoid main() { }\n");
        assertTrue(ours.contains("in vec4 AtwColor;\n#define Color AtwColor"));
        assertFalse(ours.contains("AtwLight"));
        assertFalse(ours.contains("atwNormal"));
    }

    @Test
    void somebodyElsesWayOfWritingStaysWithTheGame() {
        assertNull(CopyShader.around("in vec3 a_Position;\nvoid main() { }"));
        assertNull(CopyShader.around("in vec3 Position;\nvoid main(void) { }"));
    }

    @Test
    void withoutDataPerCopyThePlacesComeFromABlock() {
        String ours = CopyShader.blocks(ITEM);
        assertTrue(ours.contains("uniform AtwCopies { vec4 AtwCopy[1024]; };"));
        assertTrue(ours.contains("#define AtwRow2 AtwCopy[gl_InstanceID * 4 + 2]"));
        assertFalse(ours.contains("in vec4 AtwRow"));
        assertFalse(ours.contains("in ivec2 AtwLight"));
    }

    @Test
    void aBodysCornerSaysWhichPartItIs() {
        String ours = CopyShader.bones(ITEM, true);
        assertTrue(ours.contains("in int AtwNumber;"));
        assertTrue(ours.indexOf("ivec2(Color.rg * 255.0 + 0.5)") < ours.indexOf("#define Color"));
        assertTrue(ours.contains("#define UV2 atwLight()"));
        assertTrue(ours.contains("#define Normal atwNormal()"));
        assertTrue(CopyShader.bones(ITEM, false).contains("#define AtwNumber gl_InstanceID"));
        assertNull(CopyShader.bones("in vec3 Position;\nvoid main() { }", true));
    }

    @Test
    void whereTheGameFindsAttributesByNameTheyHaveNoNumber() {
        String ours = CopyShader.around(ITEM, false), head = ITEM.substring(0, ITEM.indexOf("void main()"));
        assertTrue(ours.contains("\nin vec4 AtwRow0;"));
        assertFalse(ours.substring(head.length()).contains("layout(location"));
        assertTrue(CopyShader.around(ITEM).contains("layout(location = 8) in vec4 AtwRow0;"));
        assertTrue(CopyShader.bones(ITEM, true, false).contains("\nin int AtwNumber;"));
    }
}
