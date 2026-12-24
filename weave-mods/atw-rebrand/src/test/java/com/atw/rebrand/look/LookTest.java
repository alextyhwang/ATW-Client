package com.atw.rebrand.look;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LookTest {
    @TempDir Path folder;
    private final AtomicLong clock = new AtomicLong(1_000_000);
    private final List<Look.Change> changes = Collections.synchronizedList(new ArrayList<>());
    private final ByteArrayOutputStream log = new ByteArrayOutputStream();
    private final PrintStream console = System.out;
    private FakeMinecraft fake;
    private Look look;
    private volatile Account account = new Account("01-23", FakeMinecraft.TOKEN);

    @BeforeEach void start() throws IOException {
        System.setOut(new PrintStream(log, true));
        fake = new FakeMinecraft(0, 3);
        look = new Look(ProfileApi.test(fake.address(), 2), () -> account, folder, changes::add, clock::get);
    }

    /** Whatever a test did, the token stayed in the one header that may carry it. */
    @AfterEach void theTokenStaysInItsHeader() throws IOException {
        System.setOut(console);
        fake.close();
        assertFalse(log.toString(StandardCharsets.UTF_8).contains(FakeMinecraft.TOKEN), "log");
        assertFalse(look.state().toString().contains(FakeMinecraft.TOKEN), "state");
        for (FakeMinecraft.Seen seen : fake.seen) {
            assertFalse(seen.path().contains(FakeMinecraft.TOKEN), "address");
            assertFalse(new String(seen.body(), StandardCharsets.ISO_8859_1).contains(FakeMinecraft.TOKEN), "body");
            if (seen.path().startsWith("/texture/")) assertNull(seen.authorization(), "pictures are asked for without the token");
        }
        if (Files.exists(folder.resolve("config/skins"))) try (var files = Files.list(folder.resolve("config/skins"))) {
            for (Path file : files.toList()) assertFalse(new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).contains(FakeMinecraft.TOKEN), "file");
        }
    }

    private Look.State settled() {
        long end = System.currentTimeMillis() + 8_000;
        while (look.state().busy() && System.currentTimeMillis() < end) try { Thread.sleep(5); } catch (InterruptedException stopped) { break; }
        assertFalse(look.state().busy(), "still " + look.state().doing());
        return look.state();
    }

    private Look.State open() { look.open(); return settled(); }

    private static SkinImage skin(int color, boolean slim) throws IOException { return SkinImage.read(FakeMinecraft.png(FakeMinecraft.skin(color, 0x333333, slim))); }

    // ---- Loading and looking ----

    @Test void openingShowsWhatIsWornAndSendsNoChange() {
        Look.State state = open();
        assertNull(state.problem());
        assertEquals("Tester", state.profile().name());
        assertFalse(state.skin().slim);
        assertEquals(3, state.capes().size());
        assertEquals("cape-0", state.profile().wornCape());
        assertEquals(List.of("Migrator", "Vanilla", "Common"), state.profile().capes().stream().map(Profile.Cape::name).toList());
        assertEquals(1, own(), "the skin worn now can be found again later");
        assertEquals(0, fake.changes());
        int before = fake.seen.size();
        open();
        assertEquals(before, fake.seen.size(), "opening the page again asks nothing");
        clock.addAndGet(Look.FRESH);
        open();
        assertTrue(fake.seen.size() > before, "until some minutes have passed");
    }

    @Test void aChangeInTheOtherProgramIsNoticed() {
        open();
        // Its own clock, a little later: file times only have to differ.
        Look launcher = new Look(ProfileApi.test(fake.address(), 2), () -> account, folder, change -> { }, clock::get);
        launcher.open();
        await(launcher);
        launcher.wearCape("cape-2");
        await(launcher);
        assertEquals("cape-0", look.state().profile().wornCape());
        clock.addAndGet(Look.LOOK_AGAIN);
        assertEquals("cape-2", open().profile().wornCape());
        int asked = fake.seen.size();
        clock.addAndGet(Look.LOOK_AGAIN);
        open();
        launcher.open();
        await(launcher);
        assertEquals(asked, fake.seen.size(), "and once is enough");
    }

    private static void await(Look other) {
        while (other.state().busy()) try { Thread.sleep(5); } catch (InterruptedException stopped) { return; }
    }

    // ---- The list ----

    /** A package with Minecraft's file and two skins of its own. */
    private void included() throws IOException {
        Files.createDirectories(folder.resolve("runtime/weave"));
        try (var jar = new java.util.zip.ZipOutputStream(Files.newOutputStream(folder.resolve("runtime/weave/vanilla-1.8.9.jar")))) {
            for (String name : new String[]{"steve", "alex"}) {
                jar.putNextEntry(new java.util.zip.ZipEntry("assets/minecraft/textures/entity/" + name + ".png"));
                jar.write(FakeMinecraft.png(FakeMinecraft.skin(name.length(), 7, name.equals("alex"))));
            }
        }
        Files.createDirectories(folder.resolve("branding/skins"));
        Files.write(folder.resolve("branding/skins/aa.png"), FakeMinecraft.png(FakeMinecraft.skin(0x22AA22, 1, false)));
        Files.write(folder.resolve("branding/skins/bb.png"), FakeMinecraft.png(FakeMinecraft.skin(0xAA2222, 1, false)));
        Files.writeString(folder.resolve("branding/skins/skins.json"), """
                [{"name": "Green", "texture": "aa", "slim": true}, {"name": "Gone", "texture": "cc", "slim": false},
                 {"name": "Bad", "texture": "../aa", "slim": false}, {"name": "Red", "texture": "bb", "slim": false}]""");
    }

    private Look again() {
        Look other = new Look(ProfileApi.test(fake.address(), 2), () -> account, folder, change -> { }, clock::get);
        other.open();
        await(other);
        return other;
    }

    private static List<String> names(Look look) { return look.skins().stream().map(each -> String.valueOf(each.name())).toList(); }

    /** Steve and Alex may come from a class path with the game on it. */
    private long own() { return look.skins().stream().filter(each -> each.name() == null).count(); }

    private static void gone(Look look) throws InterruptedException {
        for (int i = 0; i < 600 && look.removing(); i++) Thread.sleep(5);
        assertFalse(look.removing());
    }

    private Look.Choice named(String name) { return look.skins().stream().filter(each -> name.equals(each.name())).findFirst().orElseThrow(); }

    @Test void theIncludedSkinsComeAfterTheOnesWornBefore() throws IOException {
        included();
        open();
        assertEquals(List.of("null", "Steve", "Alex", "Green", "Red"), names(look));
        assertEquals(List.of(false, false, true, true, false), look.skins().stream().map(each -> each.skin().slim).toList(), "the arms come from the list, not from the picture");
    }

    @Test void aPackageFromBeforeHasNone() {
        open();
        assertEquals(1, own());
        assertFalse(names(look).contains("Green"));
    }

    @Test void aRemovedSkinIsGoneAtOnceAndStaysAway() throws Exception {
        included();
        open();
        SkinImage worn = look.state().skin();
        look.remove(named("Red"));
        look.remove(named("Steve"));
        look.remove(look.skins().get(0));
        assertEquals(List.of("Alex", "Green"), names(look), "without waiting for the disk");
        gone(look);
        assertEquals(List.of("Alex", "Green"), names(look));
        assertTrue(look.state().skin().same(worn), "what is worn stays on");
        assertEquals(0, fake.changes());
        assertEquals(List.of("Alex", "Green"), names(again()), "also the one the account wears, after a restart");
        // An update with another picture under the same name.
        Files.write(folder.resolve("branding/skins/bb.png"), FakeMinecraft.png(FakeMinecraft.skin(0xBB3333, 2, false)));
        assertEquals(List.of("Alex", "Green"), names(again()));
    }

    @Test void theOtherProgramSeesItWithoutAskingMinecraft() throws Exception {
        included();
        open();
        Look launcher = again();
        int asked = fake.seen.size();
        launcher.remove(launcher.skins().get(1));
        gone(launcher);
        clock.addAndGet(Look.LOOK_AGAIN);
        look.open();
        for (int i = 0; i < 600 && names(look).contains("Steve"); i++) Thread.sleep(5);
        assertEquals(names(launcher), names(look));
        assertEquals(asked, fake.seen.size());
    }

    @Test void wearingAnIncludedSkinMakesNoSecondTile() throws Exception {
        included();
        open();
        look.remove(look.skins().get(0));
        gone(look);
        look.wear(named("Green").skin());
        settled();
        assertEquals(List.of("Steve", "Alex", "Green", "Red"), names(look));
        assertEquals(List.of("Steve", "Alex", "Green", "Red"), names(again()));
        // With other arms it is one of the player's own.
        clock.addAndGet(Look.BETWEEN_CHANGES);
        look.wear(named("Green").skin().withArms(false));
        settled();
        assertEquals(List.of("null", "Steve", "Alex", "Green", "Red"), names(look));
    }

    @Test void aRemovedSkinThatIsChosenAgainIsBack() throws Exception {
        included();
        open();
        SkinImage red = named("Red").skin(), mine = skin(0x445566, false);
        look.remove(named("Red"));
        gone(look);
        look.wear(red);
        settled();
        assertTrue(names(look).contains("Red"));
        clock.addAndGet(Look.BETWEEN_CHANGES);
        look.wear(mine);
        settled();
        look.remove(look.skins().get(0));
        gone(look);
        assertTrue(look.skins().stream().noneMatch(each -> each.skin().same(mine)));
        clock.addAndGet(Look.BETWEEN_CHANGES);
        look.wear(red);
        settled();
        clock.addAndGet(Look.BETWEEN_CHANGES);
        look.wear(mine);
        settled();
        assertTrue(look.skins().get(0).skin().same(mine));
    }

    @Test void theSamePictureInAnotherFileIsTheSameSkin() throws IOException {
        BufferedImage picture = FakeMinecraft.skin(0x3E7BD6, 5, false), packed = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) packed.setRGB(x, y, picture.getRGB(x, y) >>> 24 == 0 ? 0x00123456 : picture.getRGB(x, y));
        SkinImage one = SkinImage.read(FakeMinecraft.png(picture)), two = SkinImage.read(FakeMinecraft.png(packed));
        assertFalse(java.util.Arrays.equals(one.png, two.png));
        assertTrue(one.same(two));
    }

    @Test void skinsKeptBy1_0AreStillThere() throws IOException {
        byte[] file = FakeMinecraft.png(FakeMinecraft.skin(0x102030, 5, true));
        Files.createDirectories(folder.resolve("config/skins"));
        Path old = folder.resolve("config/skins/" + SkinImage.hash(file) + "-slim.png");
        Files.write(old, file);
        RecentSkins recents = new RecentSkins(folder.resolve("config/skins"));
        assertTrue(recents.all().get(0).slim);
        recents.remember(recents.all().get(0));
        assertEquals(1, recents.all().size(), "and not twice under its new name");
        recents.remove(recents.all().get(0));
        assertTrue(recents.all().isEmpty() && !Files.exists(old));
    }

    @Test void theFrontHasBothArmsWhereTheyBelong() throws IOException {
        BufferedImage wide = skin(0x3E7BD6, false).front(), thin = skin(0x3E7BD6, true).front();
        assertEquals(0xFFC63C3C, wide.getRGB(0, 14), "the red band is on the viewer's left");
        assertEquals(0xFF3E7BD6, wide.getRGB(12, 14));
        assertEquals(0, thin.getRGB(0, 14) >>> 24);
        assertEquals(0, thin.getRGB(15, 14) >>> 24);
        assertEquals(0xFFF2C230, wide.getRGB(6, 2), "the headband lies over the hair");
    }

    @Test void choosingAFileOnlyPreviewsIt() throws IOException {
        open();
        Path file = folder.resolve("new.png");
        Files.write(file, FakeMinecraft.png(FakeMinecraft.skin(0x884422, 0x222222, true)));
        look.openFile(file);
        assertTrue(settled().opened().slim, "thin arms are recognized");
        Files.write(file, FakeMinecraft.png(new BufferedImage(100, 80, BufferedImage.TYPE_INT_ARGB)));
        look.openFile(file);
        assertEquals("A skin must be 64x64 or 64x32 pixels. This picture is 100x80.", settled().done());
        look.openFile(folder.resolve("gone.png"));
        assertEquals("This file could not be opened.", settled().done());
        assertEquals(0, fake.changes());
    }

    // ---- Changes ----

    @Test void uploadSendsTheFileAndTheArms() throws IOException {
        open();
        SkinImage skin = skin(0x112233, true);
        look.wear(skin);
        Look.State state = settled();
        FakeMinecraft.Seen sent = fake.seen.get(fake.seen.size() - 1);
        assertEquals("POST /minecraft/profile/skins", sent.method() + " " + sent.path());
        assertEquals("Bearer " + FakeMinecraft.TOKEN, sent.authorization());
        String boundary = sent.type().replace("multipart/form-data; boundary=", ""), body = new String(sent.body(), StandardCharsets.ISO_8859_1);
        assertTrue(body.startsWith("--" + boundary + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\nslim\r\n--" + boundary + "\r\n"), body.substring(0, 160));
        assertTrue(body.contains("name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n" + new String(skin.png, StandardCharsets.ISO_8859_1) + "\r\n--" + boundary + "--\r\n"));
        assertTrue(state.skin().same(skin));
        assertTrue(state.done().startsWith("Skin changed."), state.done());
        assertTrue(state.skins().get(0).skin().same(skin));
        assertEquals(2, own());
        assertEquals(1, changes.size());
        assertTrue(changes.get(0).skinChanged() && !changes.get(0).capeChanged());
    }

    @Test void armsResetAndCapesUseTheirRoutes() {
        open();
        look.wear(look.state().skin().withArms(true));
        assertTrue(settled().profile().slim());
        assertEquals(1, own(), "the same skin with other arms is not a second one");
        clock.addAndGet(Look.BETWEEN_CHANGES);
        look.wear(SkinImage.DEFAULT);
        assertSame(SkinImage.DEFAULT, settled().skin());
        assertNull(look.state().profile().skinUrl());
        assertEquals(1, own(), "and it is still there to go back to");
        clock.addAndGet(Look.BETWEEN_CHANGES);
        look.wearCape("cape-2");
        assertEquals("cape-2", settled().profile().wornCape());
        assertEquals("{\"capeId\":\"cape-2\"}", new String(fake.seen.get(fake.seen.size() - 1).body(), StandardCharsets.UTF_8));
        assertEquals("application/json", fake.seen.get(fake.seen.size() - 1).type());
        clock.addAndGet(Look.BETWEEN_CHANGES);
        look.wearCape(null);
        assertNull(settled().profile().wornCape());
        assertEquals(List.of("POST /minecraft/profile/skins", "DELETE /minecraft/profile/skins/active", "PUT /minecraft/profile/capes/active", "DELETE /minecraft/profile/capes/active"),
                fake.seen.stream().filter(s -> !s.method().equals("GET")).map(s -> s.method() + " " + s.path()).toList());
        assertNotNull(changes.get(2).cape());
        assertNull(changes.get(3).cape());
    }

    @Test void aBlankAnswerIsStillASuccess() {
        open();
        fake.mode = "blank";
        look.wearCape("cape-1");
        assertEquals("cape-1", settled().profile().wornCape());
        assertTrue(look.state().done().startsWith("Cape changed."));
    }

    @Test void wearingTheSameThingOrClickingTwiceSendsNothingMore() {
        open();
        look.wear(look.state().skin());
        look.wearCape("cape-0");
        assertEquals(0, fake.changes());
        look.wearCape("cape-1");
        look.wearCape("cape-2");
        settled();
        look.wearCape("cape-2");
        settled();
        assertEquals(1, fake.changes(), "one at a time, and not faster than the service allows");
    }

    // ---- Failures ----

    private void changeFails(String mode, Problem expected) {
        open();
        fake.mode = mode;
        look.wearCape("cape-1");
        Look.State state = settled();
        assertEquals(expected, state.problem(), mode);
        assertEquals("cape-0", state.profile().wornCape(), "the page keeps showing what is worn");
        assertTrue(changes.isEmpty());
        assertEquals(1, fake.changes(), "a failed change is not sent again");
    }

    @Test void expiredSignIn() { changeFails("401", Problem.EXPIRED); }
    @Test void suspendedAccount() { changeFails("403", Problem.FORBIDDEN); }
    @Test void capeNotOwned() { changeFails("400", Problem.CAPE); }
    @Test void brokenService() { changeFails("500", Problem.SERVICE); }
    @Test void redirectsAreNotFollowed() { changeFails("302", Problem.SERVICE); }
    @Test void noAnswer() { changeFails("hang", Problem.OFFLINE); }

    @Test void refusedPicture() throws IOException {
        open();
        fake.mode = "400";
        look.wear(skin(0x445566, false));
        assertEquals(Problem.PICTURE, settled().problem());
        assertEquals(1, own(), "a refused skin is not kept");
    }

    @Test void rateLimitLocksTheButtonsForAsLongAsAsked() {
        changeFails("429", Problem.RATE_LIMITED);
        assertEquals(45, look.waiting());
        fake.mode = "ok";
        clock.addAndGet(44_000);
        look.wearCape("cape-1");
        look.again();
        assertEquals(1, fake.changes());
        assertFalse(look.ready());
        clock.addAndGet(1_000);
        look.wearCape("cape-1");
        assertEquals("cape-1", settled().profile().wornCape());
        assertEquals(30, ProfileApi.wait("0"));
        assertEquals(60, ProfileApi.wait(""));
        assertEquals(60, ProfileApi.wait("Wed, 21 Oct 2026 07:28:00 GMT"));
        assertEquals(900, ProfileApi.wait("99999"));
    }

    @Test void signedOutSendsNothingAtAll() {
        for (String token : new String[]{null, "", "0", "FabricMC", "a token with spaces in it, long enough", "line\r\nbreak-in-a-long-enough-token"}) {
            account = new Account("0123", token);
            look.again();
            assertEquals(Problem.SIGNED_OUT, settled().problem(), String.valueOf(token));
        }
        assertTrue(fake.seen.isEmpty());
        assertEquals("Account", new Account("a", FakeMinecraft.TOKEN).toString());
    }

    @Test void offlineThenAgain() {
        fake.close();
        assertEquals(Problem.OFFLINE, open().problem());
        assertFalse(look.ready());
    }

    @Test void noProfile() {
        fake.mode = "404";
        assertEquals(Problem.NO_PROFILE, open().problem());
        fake.mode = "ok";
        look.again();
        assertNull(settled().problem());
    }

    @Test void anotherAccountStartsAfresh() {
        open();
        account = new Account("4567", FakeMinecraft.TOKEN);
        look.wearCape("cape-1");
        settled();
        assertEquals(0, fake.changes(), "the click was meant for the other account");
        assertNotNull(open().profile());
    }

    @Test void onlyThisComputerCanStandIn() {
        for (String address : new String[]{"https://example.com", "http://127.0.0.1.example.com", "http://x@127.0.0.1", "http://localhost", "https://127.0.0.1"})
            assertThrows(IllegalArgumentException.class, () -> ProfileApi.test(address, 1), address);
        assertFalse(ProfileApi.live().isTest());
        // Refused before anything is sent: not Minecraft's picture server.
        for (String address : new String[]{"http://example.com/texture/1", "https://textures.minecraft.net.example.com/a", "file:///c:/a", "not an address"})
            assertThrows(LookException.class, () -> ProfileApi.live().picture(address), address);
    }

    // ---- Files ----

    @Test void filesThatAreNoSkins() throws IOException {
        for (byte[] bytes : new byte[][]{{}, "GIF89a and some more text to be long enough".getBytes(), new byte[SkinImage.MOST_BYTES + 1]})
            assertThrows(SkinImage.Unusable.class, () -> SkinImage.read(bytes));
        byte[] good = FakeMinecraft.png(FakeMinecraft.skin(1, 2, false)), cut = java.util.Arrays.copyOf(good, 60), lying = good.clone();
        assertEquals("This file is damaged.", assertThrows(SkinImage.Unusable.class, () -> SkinImage.read(cut)).getMessage());
        // The header alone decides, so a picture claiming to be enormous is never unpacked.
        lying[16] = 0x7F;
        assertTrue(assertThrows(SkinImage.Unusable.class, () -> SkinImage.read(lying)).getMessage().contains("64x64 or 64x32"));
        for (int size : new int[]{32, 128}) {
            byte[] other = FakeMinecraft.png(new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB));
            assertThrows(SkinImage.Unusable.class, () -> SkinImage.read(other));
        }
    }

    @Test void oldSkinsGetTheirOtherArmAndLeg() throws IOException {
        BufferedImage old = FakeMinecraft.skin(0x3366AA, 0x333333, false).getSubimage(0, 0, 64, 32);
        BufferedImage image = SkinImage.read(FakeMinecraft.png(old)).picture;
        assertEquals(64, image.getHeight());
        for (int y = 0; y < 12; y++) for (int x = 0; x < 4; x++) {
            assertEquals(image.getRGB(44 + x, 20 + y), image.getRGB(36 + 3 - x, 52 + y), "front of the arm, mirrored");
            assertEquals(image.getRGB(40 + x, 20 + y), image.getRGB(40 + 3 - x, 52 + y), "outside of the arm");
            assertEquals(image.getRGB(4 + x, 20 + y), image.getRGB(20 + 3 - x, 52 + y), "front of the leg");
        }
        assertFalse(SkinImage.read(FakeMinecraft.png(old)).slim);
    }

    @Test void aSolidHatIsHiddenAndTheBodyIsNeverSeeThrough() throws IOException {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) for (int x = 32; x < 64; x++) image.setRGB(x, y, 0xFF000000);
        BufferedImage drawn = SkinImage.read(FakeMinecraft.png(image)).picture;
        assertEquals(0, drawn.getRGB(40, 8) >>> 24);
        assertEquals(255, drawn.getRGB(8, 8) >>> 24);
        assertEquals(255, drawn.getRGB(20, 52) >>> 24);
    }

    @Test void heavyFilesArePackedAgainWithTheSamePixels() throws IOException {
        byte[] plain = FakeMinecraft.png(FakeMinecraft.skin(0x778899, 0x111111, false)), text = new byte[40_000];
        // A text block of 40 kB, as painting programs like to add, right after the header.
        ByteArrayOutputStream chunk = new ByteArrayOutputStream(), heavy = new ByteArrayOutputStream();
        chunk.writeBytes("tEXtComment\0".getBytes(StandardCharsets.ISO_8859_1));
        java.util.Arrays.fill(text, (byte) 'x');
        chunk.writeBytes(text);
        java.util.zip.CRC32 sum = new java.util.zip.CRC32();
        sum.update(chunk.toByteArray());
        heavy.write(plain, 0, 33);
        heavy.writeBytes(java.nio.ByteBuffer.allocate(4).putInt(chunk.size() - 4).array());
        heavy.writeBytes(chunk.toByteArray());
        heavy.writeBytes(java.nio.ByteBuffer.allocate(4).putInt((int) sum.getValue()).array());
        heavy.write(plain, 33, plain.length - 33);
        SkinImage skin = SkinImage.read(heavy.toByteArray()), light = SkinImage.read(plain);
        assertTrue(skin.png.length <= SkinImage.SENT_BYTES, "sent " + skin.png.length);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) assertEquals(light.picture.getRGB(x, y), skin.picture.getRGB(x, y));
        assertArrayEquals(plain, light.png, "a normal file is sent as it is");
    }

    @Test void recentSkinsKeepTheNewest() throws IOException {
        RecentSkins recents = new RecentSkins(folder.resolve("kept"));
        assertTrue(recents.all().isEmpty());
        Files.createDirectories(folder.resolve("kept"));
        Files.writeString(folder.resolve("kept/mine.png"), "not ours");
        List<SkinImage> worn = new ArrayList<>();
        for (int i = 0; i < RecentSkins.MOST + 2; i++) { worn.add(skin(0x050505 * i + 7, i % 2 == 0)); assertTrue(recents.remember(worn.get(i))); }
        List<SkinImage> kept = recents.all();
        assertEquals(RecentSkins.MOST, kept.size());
        for (int i = 0; i < RecentSkins.MOST; i++) assertTrue(kept.get(i).same(worn.get(RecentSkins.MOST + 1 - i)), "place " + i);
        recents.remember(worn.get(4));
        assertTrue(recents.all().get(0).same(worn.get(4)));
        assertTrue(Files.exists(folder.resolve("kept/mine.png")), "other files are left alone");
        try (var files = Files.list(folder.resolve("kept"))) { assertEquals(RecentSkins.MOST + 1, files.count()); }
    }
}
