package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Reads what src/core/shaders/shaderservice.cpp writes. */
class ShaderLinkTest {
    @Test void looksAndTasksArriveAsTheLauncherSendsThem() throws Exception {
        ShaderLink link = new ShaderLink();
        link.take("{\"is\":\"load\",\"later\":false,\"pack\":\"BSL.zip\"}");
        link.take("{\"is\":\"load\",\"later\":true,\"pack\":\"\"}");
        link.take("{\"is\":\"renderer\",\"name\":\"opengl\"}");
        assertNull(link.state());
        assertEquals(new ShaderLink.Task("BSL.zip", false, null), link.tasks.poll());
        assertEquals(new ShaderLink.Task("", true, null), link.tasks.poll());
        assertEquals(new ShaderLink.Task(null, true, "opengl"), link.tasks.poll());
        link.take("{\"folder\":\"C:/x/shaderpacks\",\"is\":\"state\",\"level\":1,\"levels\":true,\"offer\":{\"action\":3,\"button\":\"Use Low\",\"level\":0,\"text\":\"31 FPS is low. Low is faster.\"},\"rows\":["
                + "{\"active\":false,\"key\":\"\",\"kind\":\"off\",\"line\":\"as it is\",\"name\":\"Off\",\"note\":\"\",\"progress\":-1},"
                + "{\"active\":true,\"key\":\"bsl\",\"kind\":\"look\",\"line\":\"warm\",\"name\":\"BSL\",\"note\":\"41%\",\"progress\":0.41},"
                + "{\"active\":false,\"key\":\"gone\",\"kind\":\"look\",\"line\":\"\",\"name\":\"Gone\",\"note\":\"\",\"progress\":-1},"
                + "{\"active\":false,\"key\":\"\",\"kind\":\"header\",\"line\":\"\",\"name\":\"Your own\",\"note\":\"\",\"progress\":-1}"
                + "],\"status\":\"ok\"}");
        ShaderLink.State state = link.state();
        assertTrue(state.levels() && state.level() == 1 && state.status().equals("ok") && state.folder().endsWith("shaderpacks"));
        assertEquals(new ShaderLink.Offer("31 FPS is low. Low is faster.", "Use Low", 3, 0), state.offer());
        ShaderLink.Row look = state.rows().get(1);
        assertTrue(state.rows().get(0).card() && look.card() && look.active && !state.rows().get(3).card());
        assertEquals(0.41, look.progress);
    }
}
