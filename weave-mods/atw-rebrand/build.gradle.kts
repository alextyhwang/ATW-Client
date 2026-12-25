plugins {
    id("net.weavemc.gradle") version "1.4.1"
}
group = "com.atw.ports"
version = "0.1.0-atw-weave1.4.1"
weave {
    configure {
        name = "ATW Rebrand"
        modId = "atw-rebrand"
        entryPoints = listOf("com.atw.rebrand.ATWRebrand")
        // Append only logo resources after user packs; no per-frame hook.
        // The two log hooks keep the access token and Hypixel's item-entity
        // error spam out of latest.log; both patch one log statement only.
        hooks = listOf(
            "com.atw.rebrand.hook.BrandingResourcesHook",
            "com.atw.rebrand.hook.SessionLogRedactionHook",
            "com.atw.rebrand.hook.LeaveHook",
            "com.atw.rebrand.hook.ItemEntityLogHook",
            // Menu look only: Lunar's shared buttons and main menu, and vanilla buttons.
            "com.atw.rebrand.hook.LunarMenuHook",
            "com.atw.rebrand.hook.ScreenGateHook",
            "com.atw.rebrand.hook.GuiButtonHook",
            "com.atw.rebrand.hook.GameScreenHook",
            "com.atw.rebrand.hook.SoundHook",
            // Cancel and Esc on "Connecting to the server".
            "com.atw.rebrand.hook.ConnectHook",
            "com.atw.rebrand.hook.CloseHook",
            "com.atw.rebrand.hook.DebugScreenHook",
            "com.atw.rebrand.hook.FullScreenHook",
            "com.atw.rebrand.hook.IconHook", "com.atw.rebrand.hook.RetinaHook", "com.atw.rebrand.hook.CornerHook",
            "com.atw.rebrand.hook.AnswerHook",
            "com.atw.rebrand.hook.FramesHook",
            "com.atw.rebrand.hook.KeysHook",
            // The mark of a player's client after the name.
            "com.atw.rebrand.hook.MarkHook"
        )
        mcpMappings()
    }
    version("1.8.9")
    configuration.set(configuration.get().copy(compiledFor = "1.8.9"))
}
repositories {
    mavenCentral()
    maven("https://gitlab.com/api/v4/projects/80566527/packages/maven")
}
dependencies {
    compileOnly("net.weavemc.api:api:1.4.1")
    compileOnly("net.weavemc.api:api-v1_8:1.4.1")
    testImplementation("net.weavemc.api:api:1.4.1")
    testImplementation("net.weavemc.api:api-v1_8:1.4.1")
    testImplementation(files(sourceSets.main.get().compileClasspath))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testImplementation("org.mockito:mockito-core:5.15.2")
    testImplementation("org.ow2.asm:asm-util:9.9.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(17))
    withSourcesJar()
}
tasks.jar {
    archiveBaseName.set("ATWRebrand")
    exclude("atw-levelhead-local.properties")
}
tasks.processResources {
    from("../../res/lunar-overrides") { into("atw-branding") }
    from("../../res/fonts/ATW-Pixel.ttf") { into("atw-rebrand") }
    for (words in listOf("mod-texts", "mod-tabs", "search-words", "settings-shown")) from("../../res/$words.json") { into("atw-rebrand") }
    from("../../res/menu") { include("*.jpg", "CREDITS.txt"); into("atw-rebrand/menu") }
    from("../../res/marks/page.png") { rename { "marks.png" }; into("atw-rebrand") }
    from("../../res/sounds") { include("techno.ogg", "ready.ogg"); into("atw-rebrand/sounds") }
    from("../../res/mod-icons") { include("*.png"); exclude("sheet.png"); into("atw-rebrand/icons") }
    // The plugin generates the authoritative 1.4.1 metadata from weave.configure.
    exclude("weave.mod.json", "atw-levelhead-local.properties")
}
tasks.test {
    useJUnitPlatform()
    // Keep config/cache writes from tests inside this staged module.
    systemProperty("user.home", layout.buildDirectory.dir("test-home").get().asFile.absolutePath)
    // Optional real-class check: point ATW_NAMED_JAR at Weave's mcp-named 1.8.9 jar.
    systemProperty("atw.namedJar", System.getenv("ATW_NAMED_JAR") ?: "")
    // Optional: point ATW_LUNAR_JAR at the pinned lunar.jar to check the menu hooks on it.
    systemProperty("atw.lunarJar", System.getenv("ATW_LUNAR_JAR") ?: "")
    // Optional: point ATW_BAKED at a package's bake.cache to check the marks of players' clients on Lunar's finished classes.
    systemProperty("atw.baked", System.getenv("ATW_BAKED") ?: "")
    // Optional: point ATW_OPTIFINE_JAR at an mcp-named game with OptiFine in it to check its options.
    systemProperty("atw.optifineJar", System.getenv("ATW_OPTIFINE_JAR") ?: "")
}

// The driver of scripts/tests/connect: a mod of its own, only for test packages.
val driver by sourceSets.creating { compileClasspath += sourceSets.main.get().compileClasspath }
tasks.register<Jar>("driverJar") {
    archiveBaseName.set("ATWConnectDrive")
    from(driver.output)
}

tasks.named<Jar>("sourcesJar") {
    exclude("atw-levelhead-local.properties")
}
