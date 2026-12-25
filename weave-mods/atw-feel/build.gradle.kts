plugins {
    id("net.weavemc.gradle") version "1.4.1"
}
group = "com.atw"
version = "0.1.0"
weave {
    configure {
        name = "ATW Low Ping Feel"
        modId = "atw-feel"
        entryPoints = listOf("com.atw.feel.Feel")
        hooks = listOf("GameHook", "PickHook", "PlayerHook", "HurtHook", "ServerHook", "ShowHook", "BurstHook", "ParticleHook", "MoveHook", "SizeHook").map { "com.atw.feel.hook.$it" }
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
    archiveBaseName.set("ATWFeel")
}
tasks.processResources {
    // The plugin generates the authoritative 1.4.1 metadata from weave.configure.
    exclude("weave.mod.json")
}
tasks.test {
    useJUnitPlatform()
    systemProperty("user.home", layout.buildDirectory.dir("test-home").get().asFile.absolutePath)
}

// The test driver: a mod of its own, only for test packages.
val driver by sourceSets.creating { compileClasspath += sourceSets.main.get().compileClasspath + sourceSets.main.get().output }
tasks.register<Jar>("driverJar") {
    archiveBaseName.set("ATWFeelDrive")
    from(driver.output)
}
