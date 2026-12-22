import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.4.21"
    id("me.modmuss50.mod-publish-plugin") version "2.2.1"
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
    maven("https://maven.minecraftforge.net/") { content { includeGroup("net.minecraftforge") } }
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
    compileOnly("net.minecraftforge:javafmllanguage:1.20.1-47.4.32") { isTransitive = false }
    compileOnly("net.minecraftforge:fmlloader:1.20.1-47.4.32") { isTransitive = false }
    compileOnly("net.minecraftforge:mergetool:1.1.5:api") { isTransitive = false }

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
    filesMatching(listOf("fabric.mod.json", "META-INF/neoforge.mods.toml", "META-INF/mods.toml")) { expand(props) }
}

// One jar per loader: the same classes, each with its own metadata and entrypoint.
val fabricJar = tasks.register<Jar>("fabricJar") {
    group = "build"
    archiveClassifier = "fabric"
    from(sourceSets.main.get().output)
    from("LICENSE")
    exclude("pack.mcmeta", "META-INF/neoforge.mods.toml", "META-INF/mods.toml", "dev/hopline/steam/neoforge/**", "dev/hopline/steam/forge/**")
}
val neoforgeJar = tasks.register<Jar>("neoforgeJar") {
    group = "build"
    archiveClassifier = "neoforge"
    from(sourceSets.main.get().output)
    from("LICENSE")
    exclude("pack.mcmeta", "fabric.mod.json", "META-INF/mods.toml", "dev/hopline/steam/fabric/**", "dev/hopline/steam/forge/**")
}
// Forge 1.20.1 only. The add-on has no Minecraft code, so the jar needs no SRG remapping. It does need
// pack.mcmeta (pack_format 15), or Forge warns at startup and skips the lang files.
val forgeJar = tasks.register<Jar>("forgeJar") {
    group = "build"
    archiveClassifier = "forge"
    from(sourceSets.main.get().output)
    from("LICENSE")
    exclude("fabric.mod.json", "META-INF/neoforge.mods.toml", "dev/hopline/steam/fabric/**", "dev/hopline/steam/neoforge/**")
}
tasks.jar { enabled = false }
tasks.assemble { dependsOn(fabricJar, neoforgeJar, forgeJar) }

// Publishing to Modrinth and CurseForge: `./gradlew publishMods`, one version per loader. Tokens come
// from MODRINTH_TOKEN / CURSEFORGE_TOKEN; without them (or without a project id) it is a dry run.
// The changelog comes from CHANGELOG.
val modrinthId = (findProperty("publish.modrinth") as String?).orEmpty()
val curseforgeId = (findProperty("publish.curseforge") as String?).orEmpty()
// CurseForge rejects a relation to a project it has not approved yet: -Pcurseforge.hopline=false leaves it out.
val curseforgeHopline = findProperty("curseforge.hopline") != "false"

// Minecraft versions Hopline 1.1.1 ships for, per loader (the add-on itself has no Minecraft code).
val fabricMcVersions = listOf("1.20", "1.20.1", "1.21", "1.21.1", "1.21.11", "26.1.2", "26.2", "26.3", "26.4.1")
val neoforgeMcVersions = listOf("1.21", "1.21.1", "1.21.11", "26.1.2", "26.2", "26.3")
val forgeMcVersions = listOf("1.20.1")

publishMods {
    changelog = providers.environmentVariable("CHANGELOG").orElse("See https://github.com/Gnevoo/hopline-steam/releases")
    type = STABLE
    dryRun = providers.environmentVariable("MODRINTH_TOKEN").orNull == null ||
        providers.environmentVariable("CURSEFORGE_TOKEN").orNull == null ||
        modrinthId.isBlank() || curseforgeId.isBlank()

    val fabric = publishOptions {
        file = fabricJar.flatMap { it.archiveFile }
        displayName = "Hopline Steam $modVersion (Fabric)"
        version = "$modVersion+fabric"
        modLoaders.add("fabric")
    }
    val neoforge = publishOptions {
        file = neoforgeJar.flatMap { it.archiveFile }
        displayName = "Hopline Steam $modVersion (NeoForge)"
        version = "$modVersion+neoforge"
        modLoaders.add("neoforge")
    }
    val forge = publishOptions {
        file = forgeJar.flatMap { it.archiveFile }
        displayName = "Hopline Steam $modVersion (Forge)"
        version = "$modVersion+forge"
        modLoaders.add("forge")
    }

    modrinth("modrinthFabric") {
        from(fabric.get())
        accessToken = providers.environmentVariable("MODRINTH_TOKEN")
        projectId = modrinthId
        minecraftVersions.addAll(fabricMcVersions)
        requires("hopline", "fabric-language-kotlin")
    }
    modrinth("modrinthNeoforge") {
        from(neoforge.get())
        accessToken = providers.environmentVariable("MODRINTH_TOKEN")
        projectId = modrinthId
        minecraftVersions.addAll(neoforgeMcVersions)
        requires("hopline", "kotlin-for-forge")
    }
    curseforge("curseforgeFabric") {
        from(fabric.get())
        accessToken = providers.environmentVariable("CURSEFORGE_TOKEN")
        projectId = curseforgeId
        minecraftVersions.addAll(fabricMcVersions)
        javaVersions.addAll(JavaVersion.VERSION_17, JavaVersion.VERSION_21, JavaVersion.VERSION_25)
        clientRequired = true
        serverRequired = false
        requires("fabric-language-kotlin")
        if (curseforgeHopline) requires("hopline")
    }
    curseforge("curseforgeNeoforge") {
        from(neoforge.get())
        accessToken = providers.environmentVariable("CURSEFORGE_TOKEN")
        projectId = curseforgeId
        minecraftVersions.addAll(neoforgeMcVersions)
        javaVersions.addAll(JavaVersion.VERSION_21, JavaVersion.VERSION_25)
        clientRequired = true
        serverRequired = false
        requires("kotlin-for-forge")
        if (curseforgeHopline) requires("hopline")
    }
    modrinth("modrinthForge") {
        from(forge.get())
        accessToken = providers.environmentVariable("MODRINTH_TOKEN")
        projectId = modrinthId
        minecraftVersions.addAll(forgeMcVersions)
        requires("hopline", "kotlin-for-forge")
    }
    curseforge("curseforgeForge") {
        from(forge.get())
        accessToken = providers.environmentVariable("CURSEFORGE_TOKEN")
        projectId = curseforgeId
        minecraftVersions.addAll(forgeMcVersions)
        javaVersions.addAll(JavaVersion.VERSION_17)
        clientRequired = true
        serverRequired = false
        requires("kotlin-for-forge")
        if (curseforgeHopline) requires("hopline")
    }
}
