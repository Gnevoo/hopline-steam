import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.4.21"
}

val modId = property("mod.id") as String
val modVersion = property("mod.version") as String
group = property("mod.group") as String
version = modVersion
base.archivesName = "hopline-steam"

repositories {
    // A Maven repository holding Hopline: -Phopline.repo=<path or URL> (default: ../hopline/build/repo).
    val hoplineRepo = (findProperty("hopline.repo") as String?) ?: "../hopline/build/repo"
    maven(if (hoplineRepo.contains("://")) uri(hoplineRepo) else file(hoplineRepo).toURI()) {
        name = "Hopline"
        content { includeGroup("dev.hopline") }
    }
    // Or Maven Local, after `./gradlew publishToMavenLocal` in a Hopline checkout.
    mavenLocal { content { includeGroup("dev.hopline") } }
    mavenCentral()
    maven("https://maven.fabricmc.net/") { content { includeGroup("net.fabricmc") } }
    maven("https://maven.neoforged.net/releases/") { content { includeGroupByRegex("net\\.neoforged.*") } }
}

dependencies {
    // Everything is provided at runtime: Minecraft ships JNA (5.12.1 in 1.20.1, newer later) and
    // SLF4J, Fabric Language Kotlin / Kotlin for Forge ship Kotlin, and Hopline is required.
    compileOnly(kotlin("stdlib"))
    compileOnly("dev.hopline:${property("hopline.artifact")}:${property("hopline.version")}") { isTransitive = false }
    compileOnly("net.java.dev.jna:jna:5.12.1")
    compileOnly("net.java.dev.jna:jna-platform:5.12.1")
    compileOnly("org.slf4j:slf4j-api:2.0.9")
    compileOnly("net.fabricmc:fabric-loader:0.16.9") { isTransitive = false }
    compileOnly("net.neoforged.fancymodloader:loader:4.0.31") { isTransitive = false }
    compileOnly("net.neoforged:mergetool:2.0.0:api") { isTransitive = false }

    testImplementation(kotlin("test-junit5"))
    testImplementation("dev.hopline:${property("hopline.artifact")}:${property("hopline.version")}") { isTransitive = false }
    testImplementation("net.java.dev.jna:jna:5.12.1")
    testImplementation("net.java.dev.jna:jna-platform:5.12.1")
    testImplementation("org.slf4j:slf4j-api:2.0.9")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testRuntimeOnly("org.slf4j:slf4j-simple:2.0.9")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    // Compile-only jars built for Java 21 (Hopline's 1.21.1 jar, FML) are fine to compile against:
    // the add-on itself targets Java 17 and touches only version-independent API.
    disableAutoTargetJvm()
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    val props = mapOf("version" to modVersion, "mod_id" to modId)
    inputs.properties(props)
    filesMatching(listOf("fabric.mod.json", "META-INF/neoforge.mods.toml")) { expand(props) }
}

// One jar per loader: the same classes, each with its own metadata and entrypoint.
val fabricJar = tasks.register<Jar>("fabricJar") {
    group = "build"
    archiveClassifier = "fabric"
    from(sourceSets.main.get().output)
    from("LICENSE")
    exclude("META-INF/neoforge.mods.toml", "dev/hopline/steam/neoforge/**")
}
val neoforgeJar = tasks.register<Jar>("neoforgeJar") {
    group = "build"
    archiveClassifier = "neoforge"
    from(sourceSets.main.get().output)
    from("LICENSE")
    exclude("fabric.mod.json", "dev/hopline/steam/fabric/**")
}
tasks.jar { enabled = false }
tasks.assemble { dependsOn(fabricJar, neoforgeJar) }
