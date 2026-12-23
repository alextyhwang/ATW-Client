package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Reads what src/core/shaders/shaderservice.cpp writes. */
class ShaderLinkTest {
    @Test void looksAndTasksArriveAsTheLauncherSendsThem(@TempDir Path folder) throws Exception {
        Path picture = folder.resolve("bsl.png");
        ImageIO.write(new BufferedImage(2, 1, BufferedImage.TYPE_INT_RGB), "png", picture.toFile());
        String path = picture.toString().replace('\\', '/');
        ShaderLink link = new ShaderLink();
        link.take("{\"is\":\"load\",\"later\":false,\"pack\":\"BSL.zip\"}");
        link.take("{\"is\":\"load\",\"later\":true,\"pack\":\"\"}");
        link.take("{\"is\":\"renderer\",\"name\":\"opengl\"}");
        assertNull(link.state());
        assertEquals(new ShaderLink.Task("BSL.zip", false, null), link.tasks.poll());
        assertEquals(new ShaderLink.Task("", true, null), link.tasks.poll());
        assertEquals(new ShaderLink.Task(null, true, "opengl"), link.tasks.poll());
        link.take("{\"folder\":\"C:/x/shaderpacks\",\"is\":\"state\",\"level\":1,\"levels\":true,\"offer\":{\"action\":3,\"button\":\"Use Low\",\"level\":0,\"text\":\"31 FPS is low. Low is faster.\"},\"rows\":["
                + "{\"active\":false,\"key\":\"\",\"kind\":\"off\",\"line\":\"as it is\",\"name\":\"Off\",\"note\":\"\",\"picture\":\"\",\"progress\":-1},"
                + "{\"active\":true,\"key\":\"bsl\",\"kind\":\"look\",\"line\":\"warm\",\"name\":\"BSL\",\"note\":\"41%\",\"picture\":\"" + path + "\",\"progress\":0.41},"
                + "{\"active\":false,\"key\":\"gone\",\"kind\":\"look\",\"line\":\"\",\"name\":\"Gone\",\"note\":\"\",\"picture\":\"" + path + ".missing\",\"progress\":-1},"
                + "{\"active\":false,\"key\":\"\",\"kind\":\"header\",\"line\":\"\",\"name\":\"Your own\",\"note\":\"\",\"picture\":\"\",\"progress\":-1}"
                + "],\"status\":\"ok\"}");
        ShaderLink.State state = link.state();
        assertTrue(state.levels() && state.level() == 1 && state.status().equals("ok") && state.folder().endsWith("shaderpacks"));
        assertEquals(new ShaderLink.Offer("31 FPS is low. Low is faster.", "Use Low", 3, 0), state.offer());
        ShaderLink.Row look = state.rows().get(1);
        assertTrue(state.rows().get(0).tile() && look.tile() && look.active && !state.rows().get(3).tile());
        assertEquals(0.41, look.progress);
        assertEquals(2, link.picture(look.picture).getWidth());
        assertNull(link.picture(state.rows().get(2).picture), "a missing picture is no trouble");
    }
}
