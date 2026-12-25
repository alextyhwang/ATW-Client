package com.atw.rebrand;

import com.atw.rebrand.hook.LunarLogoResourceHook;
import com.atw.rebrand.hook.MenuLogoOverlayHook;
import java.security.MessageDigest;
import java.util.HexFormat;
import net.weavemc.api.Hook;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RebrandTest {
    @Test void brandingLayerWinsWithoutChangingOriginalListOrUnrelatedResources() throws Exception {
        net.minecraft.client.resources.IResourcePack user = mock(net.minecraft.client.resources.IResourcePack.class);
        java.util.List<net.minecraft.client.resources.IResourcePack> original = java.util.List.of(user);
        java.util.List<net.minecraft.client.resources.IResourcePack> layered = BrandingResources.append(original);
        assertEquals(1, original.size());
        assertSame(user, layered.get(0));
        assertTrue(layered.get(1) instanceof BrandingResources);
        assertEquals(2, BrandingResources.append(layered).size());
        BrandingResources brand = (BrandingResources) layered.get(1);
        assertTrue(brand.resourceExists(new net.minecraft.util.ResourceLocation("lunar", "logo/logo-branding-215x33.png")));
        assertFalse(brand.resourceExists(new net.minecraft.util.ResourceLocation("minecraft", "textures/blocks/stone.png")));
        assertFalse(brand.resourceExists(new net.minecraft.util.ResourceLocation("lunar", "backgrounds/splash.png")));
        try (java.io.InputStream stream = brand.getInputStream(new net.minecraft.util.ResourceLocation("lunar", "logo/logo-128x117.png"))) {
            assertEquals(128, javax.imageio.ImageIO.read(stream).getWidth());
        }
    }

    @Test void resourceReloadHookIsIdempotentAndVerifiable() throws Exception {
        ClassNode node = new ClassNode(); node.name = "net/minecraft/client/resources/SimpleReloadableResourceManager";
        node.superName = "java/lang/Object";
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, "reloadResources", "(Ljava/util/List;)V", null, null);
        method.instructions.add(new InsnNode(Opcodes.RETURN)); method.maxLocals=2; method.maxStack=1; node.methods.add(method);
        com.atw.rebrand.hook.BrandingResourcesHook hook = new com.atw.rebrand.hook.BrandingResourcesHook();
        hook.transform(node, mock(Hook.AssemblerConfig.class)); int size = method.instructions.size();
        hook.transform(node, mock(Hook.AssemblerConfig.class)); assertEquals(size,method.instructions.size());
        new Analyzer<>(new BasicVerifier()).analyze(node.name,method);
    }
    @Test void packagedLogoIsAnAtwBadge() throws Exception {
        try (java.io.InputStream resource = getClass().getResourceAsStream("/atw-rebrand/logo.png")) {
            assertNotNull(resource);
            java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(resource);
            assertNotNull(image);
            assertEquals(1024, image.getWidth());
            assertEquals(1024, image.getHeight());
        }
        assertEquals("ATW Client", ATWRebrand.NAME);
    }

    @Test void fallbackRenderHookRemainsIdempotentAndVerifiable() throws Exception {
        ClassNode node = new ClassNode();
        node.name = "net/minecraft/client/gui/GuiScreen";
        node.superName = "java/lang/Object";
        MethodNode draw = new MethodNode(Opcodes.ACC_PUBLIC, "drawScreen", "(IIF)V", null, null);
        draw.instructions.add(new InsnNode(Opcodes.RETURN));
        draw.maxLocals = 4; draw.maxStack = 2;
        node.methods.add(draw);
        MenuLogoOverlayHook hook = new MenuLogoOverlayHook();
        hook.transform(node, mock(Hook.AssemblerConfig.class));
        int count = draw.instructions.size();
        hook.transform(node, mock(Hook.AssemblerConfig.class));
        assertEquals(count, draw.instructions.size());
        assertTrue(java.util.Arrays.stream(draw.instructions.toArray()).anyMatch(i ->
                i instanceof MethodInsnNode && ((MethodInsnNode) i).name.equals("render")
                && ((MethodInsnNode) i).owner.equals("com/atw/rebrand/render/MenuLogoOverlay")));
        new Analyzer<>(new BasicVerifier()).analyze(node.name, draw);
    }

    private static MethodNode sessionLogInit() {
        MethodNode init = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        InsnList code = init.instructions;
        String sb = "java/lang/StringBuilder";
        String append = "(Ljava/lang/String;)Ljava/lang/StringBuilder;";
        code.add(new FieldInsnNode(Opcodes.GETSTATIC, "net/minecraft/client/Minecraft", "logger", "Lorg/apache/logging/log4j/Logger;"));
        code.add(new TypeInsnNode(Opcodes.NEW, sb)); code.add(new InsnNode(Opcodes.DUP));
        code.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, sb, "<init>", "()V", false));
        code.add(new LdcInsnNode("(Session ID is "));
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "append", append, false));
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        code.add(new FieldInsnNode(Opcodes.GETFIELD, "net/minecraft/client/Minecraft", "session", "Lnet/minecraft/util/Session;"));
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "net/minecraft/util/Session", "getSessionID", "()Ljava/lang/String;", false));
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "append", append, false));
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "toString", "()Ljava/lang/String;", false));
        code.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, "org/apache/logging/log4j/Logger", "info", "(Ljava/lang/String;)V", true));
        // A later, unrelated getSessionID call must stay.
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        code.add(new FieldInsnNode(Opcodes.GETFIELD, "net/minecraft/client/Minecraft", "session", "Lnet/minecraft/util/Session;"));
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "net/minecraft/util/Session", "getSessionID", "()Ljava/lang/String;", false));
        code.add(new InsnNode(Opcodes.POP));
        code.add(new InsnNode(Opcodes.RETURN));
        init.maxLocals = 1; init.maxStack = 4;
        return init;
    }

    private static long count(MethodNode method, java.util.function.Predicate<AbstractInsnNode> test) {
        return java.util.Arrays.stream(method.instructions.toArray()).filter(test).count();
    }

    private static boolean isCall(AbstractInsnNode insn, String name) {
        return insn instanceof MethodInsnNode && ((MethodInsnNode) insn).name.equals(name);
    }

    @Test void sessionTokenIsRedactedOnlyInTheLogLine() throws Exception {
        ClassNode node = new ClassNode(); node.name = "net/minecraft/client/Minecraft"; node.superName = "java/lang/Object";
        MethodNode init = sessionLogInit(); node.methods.add(init);
        com.atw.rebrand.hook.SessionLogRedactionHook hook = new com.atw.rebrand.hook.SessionLogRedactionHook();
        hook.transform(node, mock(Hook.AssemblerConfig.class));
        assertEquals(1, count(init, i -> isCall(i, "getSessionID")), "only the logged call is replaced");
        assertEquals(1, count(init, i -> i instanceof LdcInsnNode && "<redacted by ATW>".equals(((LdcInsnNode) i).cst)));
        int size = init.instructions.size();
        hook.transform(node, mock(Hook.AssemblerConfig.class));
        assertEquals(size, init.instructions.size(), "idempotent");
        new Analyzer<>(new BasicVerifier()).analyze(node.name, init);
    }

    private static MethodNode itemEntityGetter() {
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, "getEntityItem", "()Lnet/minecraft/item/ItemStack;", null, null);
        InsnList code = method.instructions;
        String sb = "java/lang/StringBuilder";
        LabelNode present = new LabelNode(), noWorld = new LabelNode(), line = new LabelNode();
        code.add(new InsnNode(Opcodes.ACONST_NULL)); code.add(new VarInsnNode(Opcodes.ASTORE, 1));
        code.add(new VarInsnNode(Opcodes.ALOAD, 1)); code.add(new JumpInsnNode(Opcodes.IFNONNULL, present));
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        code.add(new FieldInsnNode(Opcodes.GETFIELD, "net/minecraft/entity/item/EntityItem", "worldObj", "Lnet/minecraft/world/World;"));
        code.add(new JumpInsnNode(Opcodes.IFNULL, noWorld));
        code.add(line); code.add(new LineNumberNode(299, line));
        code.add(new FieldInsnNode(Opcodes.GETSTATIC, "net/minecraft/entity/item/EntityItem", "logger", "Lorg/apache/logging/log4j/Logger;"));
        code.add(new TypeInsnNode(Opcodes.NEW, sb)); code.add(new InsnNode(Opcodes.DUP));
        code.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, sb, "<init>", "()V", false));
        code.add(new LdcInsnNode("Item entity "));
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
        code.add(new InsnNode(Opcodes.ICONST_5));
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "append", "(I)Ljava/lang/StringBuilder;", false));
        code.add(new LdcInsnNode(" has no item?!"));
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, sb, "toString", "()Ljava/lang/String;", false));
        code.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, "org/apache/logging/log4j/Logger", "error", "(Ljava/lang/String;)V", true));
        code.add(noWorld);
        code.add(new InsnNode(Opcodes.ACONST_NULL)); code.add(new InsnNode(Opcodes.ARETURN));
        code.add(present);
        code.add(new VarInsnNode(Opcodes.ALOAD, 1)); code.add(new InsnNode(Opcodes.ARETURN));
        method.maxLocals = 2; method.maxStack = 3;
        return method;
    }

    @Test void itemEntityErrorSpamIsRemovedButThePlaceholderPathStays() throws Exception {
        ClassNode node = new ClassNode(); node.name = "net/minecraft/entity/item/EntityItem"; node.superName = "java/lang/Object";
        MethodNode method = itemEntityGetter(); node.methods.add(method);
        Hook.AssemblerConfig cfg = mock(Hook.AssemblerConfig.class);
        com.atw.rebrand.hook.ItemEntityLogHook hook = new com.atw.rebrand.hook.ItemEntityLogHook();
        hook.transform(node, cfg);
        verify(cfg).computeFrames();
        assertEquals(0, count(method, i -> isCall(i, "error")));
        assertEquals(0, count(method, i -> i instanceof TypeInsnNode), "no StringBuilder is built");
        assertEquals(2, count(method, i -> i.getOpcode() == Opcodes.ARETURN));
        assertEquals(1, count(method, i -> i instanceof LineNumberNode), "labels and line numbers are kept");
        int size = method.instructions.size();
        hook.transform(node, mock(Hook.AssemblerConfig.class));
        assertEquals(size, method.instructions.size(), "idempotent");
        new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
    }

    /** Optional: run both hooks on the real mcp-named 1.8.9 classes when ATW_NAMED_JAR points at them. */
    @Test void hooksMatchRealMinecraftClassesWhenAvailable() throws Exception {
        String jar = System.getProperty("atw.namedJar", "");
        org.junit.jupiter.api.Assumptions.assumeTrue(!jar.isEmpty() && new java.io.File(jar).isFile(), "ATW_NAMED_JAR not set");
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar)) {
            ClassNode minecraft = read(zip, "net/minecraft/client/Minecraft.class");
            new com.atw.rebrand.hook.SessionLogRedactionHook().transform(minecraft, mock(Hook.AssemblerConfig.class));
            MethodNode init = minecraft.methods.stream().filter(m -> m.name.equals("<init>")).findFirst().orElseThrow();
            assertEquals(0, count(init, i -> isCall(i, "getSessionID")));
            assertEquals(1, count(init, i -> i instanceof LdcInsnNode && "<redacted by ATW>".equals(((LdcInsnNode) i).cst)));
            new Analyzer<>(new BasicVerifier()).analyze(minecraft.name, init);

            ClassNode item = read(zip, "net/minecraft/entity/item/EntityItem.class");
            Hook.AssemblerConfig cfg = mock(Hook.AssemblerConfig.class);
            new com.atw.rebrand.hook.ItemEntityLogHook().transform(item, cfg);
            verify(cfg).computeFrames();
            MethodNode getter = item.methods.stream().filter(m -> m.name.equals("getEntityItem")).findFirst().orElseThrow();
            assertEquals(0, count(getter, i -> isCall(i, "error")));
            assertEquals(0, count(getter, i -> i instanceof LdcInsnNode && " has no item?!".equals(((LdcInsnNode) i).cst)));
            new Analyzer<>(new BasicVerifier()).analyze(item.name, getter);
        }
    }

    /** Optional like the one above, and on OptiFine's own F3 screen where ATW_OPTIFINE_JAR has one. */
    @Test void debugScreenCrashReportsAndServersHearOurName() throws Exception {
        for (String jar : new String[]{System.getProperty("atw.namedJar", ""), System.getProperty("atw.optifineJar", "")}) {
            org.junit.jupiter.api.Assumptions.assumeTrue(!jar.isEmpty() && new java.io.File(jar).isFile(), "ATW_NAMED_JAR or ATW_OPTIFINE_JAR not set");
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar)) {
                for (String name : new String[]{"net/minecraft/client/gui/GuiOverlayDebug", "net/minecraft/client/Minecraft$2", "net/minecraft/server/integrated/IntegratedServer$2", "net/minecraft/client/network/NetHandlerPlayClient"}) {
                    ClassNode node = read(zip, name + ".class");
                    new com.atw.rebrand.hook.DebugScreenHook().transform(node, mock(Hook.AssemblerConfig.class));
                    long names = 0;
                    for (MethodNode method : node.methods) {
                        assertEquals(0, count(method, i -> isCall(i, "getClientModName")), name);
                        names += count(method, i -> i instanceof LdcInsnNode && (name.endsWith("NetHandlerPlayClient") ? com.atw.rebrand.skin.Version.BRAND : com.atw.rebrand.skin.Version.NAME).equals(((LdcInsnNode) i).cst));
                        new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
                    }
                    // The F3 screen has a short and a long form.
                    assertEquals(name.endsWith("GuiOverlayDebug") ? 2 : 1, names, name);
                }
                // Lunar's own parts go on reading their name from the class itself.
                java.util.List<String> targets = java.util.Arrays.asList(new com.atw.rebrand.hook.DebugScreenHook().getTargets());
                assertTrue(targets.contains("net/minecraft/client/network/NetHandlerPlayClient"));
                assertFalse(targets.contains("net/minecraft/client/ClientBrandRetriever"));
            }
        }
    }

    @Test void optiFineAsksBeforeItThrowsTheWindowAway() throws Exception {
        String jar = System.getProperty("atw.optifineJar", "");
        org.junit.jupiter.api.Assumptions.assumeTrue(!jar.isEmpty() && new java.io.File(jar).isFile(), "ATW_OPTIFINE_JAR not set");
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar)) {
            ClassNode config = read(zip, "Config.class");
            config.name = com.atw.rebrand.hook.FullScreenHook.OPTIFINE;
            new com.atw.rebrand.hook.FullScreenHook().transform(config, mock(Hook.AssemblerConfig.class));
            MethodNode check = config.methods.stream().filter(m -> m.name.equals("checkDisplayMode")).findFirst().orElseThrow();
            assertEquals(0, count(check, i -> isCall(i, "setDisplayMode")));
            assertEquals(1, count(check, i -> isCall(i, "resolution")));
        }
    }

    @Test void theEffectOnTheDebugScreenHasNoForeignName() {
        assertEquals("minecraft:shaders/post/motionblur.json", com.atw.rebrand.skin.Version.shader("minecraft:shaders/post/lunar_motionblur.json"));
        assertNull(com.atw.rebrand.skin.Version.shader(null));
    }

    private static ClassNode read(java.util.zip.ZipFile zip, String entry) throws Exception {
        try (java.io.InputStream in = zip.getInputStream(zip.getEntry(entry))) {
            ClassNode node = new ClassNode();
            new org.objectweb.asm.ClassReader(in).accept(node, 0);
            return node;
        }
    }

    @Test void recoveredInactiveLogoHookOnlyMatchesTheOriginalExactResource() {
        ClassNode lunar = new ClassNode(); lunar.name = "com/moonsworth/lunar/Test";
        MethodNode method = new MethodNode();
        LdcInsnNode target = new LdcInsnNode("logo/logo-128x117.png");
        LdcInsnNode other = new LdcInsnNode("logo/other.png");
        method.instructions.add(target); method.instructions.add(other); lunar.methods.add(method);
        new LunarLogoResourceHook().transform(lunar, mock(Hook.AssemblerConfig.class));
        assertEquals("atw-rebrand/logo.png", target.cst);
        assertEquals("logo/other.png", other.cst);
        ClassNode foreign = new ClassNode(); foreign.name = "other/Test";
        MethodNode unrelated = new MethodNode();
        LdcInsnNode foreignLogo = new LdcInsnNode("logo/logo-128x117.png");
        unrelated.instructions.add(foreignLogo); foreign.methods.add(unrelated);
        new LunarLogoResourceHook().transform(foreign, mock(Hook.AssemblerConfig.class));
        assertEquals("logo/logo-128x117.png", foreignLogo.cst);
    }
}
