plugins {
    id("net.weavemc.gradle") version "1.4.1"
}
group = "com.atw.ports"
version = "0.1.0-atw-weave1.4.1"
weave {
    configure {
        name = "ATW Audio Follow"
        modId = "atw-audio-follow"
        entryPoints = listOf("com.atw.audiofollow.ATWAudioFollow")
        // No hooks: ticks come from Weave's TickEvent (Minecraft.runTick).
        // The widener only exposes SoundHandler.sndManager for the narrow reload.
        accessWideners = listOf("atw-audio-follow.accesswidener")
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
    // The policy tests are pure Java; no game classes are loaded.
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(17))
    withSourcesJar()
}
tasks.jar {
    archiveBaseName.set("ATWAudioFollow")
}
tasks.processResources {
    // The plugin generates the authoritative 1.4.1 metadata from weave.configure.
    exclude("weave.mod.json")
}
tasks.test {
    useJUnitPlatform()
    systemProperty("user.home", layout.buildDirectory.dir("test-home").get().asFile.absolutePath)
}
