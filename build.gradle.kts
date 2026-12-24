import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import groovy.json.JsonSlurper
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.zip.ZipFile

buildscript {
    repositories { mavenCentral() }
    dependencies { classpath("org.ow2.asm:asm:9.8") } // to check the relocated jars
}

plugins {
    kotlin("jvm") version "2.4.21"
    id("com.gradleup.shadow") version "9.6.1"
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

/** Forge 1.12.2's entry point is apart: its `@Mod` has the name of the newer one, with other parameters. */
val forge12: SourceSet by sourceSets.creating

/** What the old Forge jars carry, relocated: Kotlin for Forge has no recent Kotlin there. */
val shade: Configuration by configurations.creating { isCanBeConsumed = false }

/** JNA as Minecraft 1.12.2 and 1.16.5 have it. */
val oldJna: Configuration by configurations.creating { isCanBeConsumed = false }

dependencies {
    shade(kotlin("stdlib"))
    oldJna("net.java.dev.jna:jna:4.4.0")
    oldJna("net.java.dev.jna:platform:3.4.0")
    "forge12CompileOnly"("net.minecraftforge:forge:1.12.2-14.23.5.2864:universal") { isTransitive = false }
    "forge12CompileOnly"("org.apache.logging.log4j:log4j-api:2.8.1")
    "forge12CompileOnly"(sourceSets.main.get().output)
    "forge12CompileOnly"("dev.hopline:${property("hopline.artifact")}:${property("hopline.version")}") { isTransitive = false }
    "forge12CompileOnly"(kotlin("stdlib"))

    // Everything is provided at runtime: Minecraft ships JNA (4.4.0 in 1.12.2 and 1.16.5, 5.12.1 in
    // 1.20.1, newer later) and Log4j, Fabric Language Kotlin / Kotlin for Forge ship Kotlin (the Forge
    // jars before 1.20.1 carry it), and Hopline is required.
    compileOnly(kotlin("stdlib"))
    compileOnly("dev.hopline:${property("hopline.artifact")}:${property("hopline.version")}") { isTransitive = false }
    compileOnly("net.java.dev.jna:jna:5.12.1")
    compileOnly("net.java.dev.jna:jna-platform:5.12.1")
    compileOnly("org.apache.logging.log4j:log4j-api:2.8.1")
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
    testImplementation("org.apache.logging.log4j:log4j-api:2.8.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testRuntimeOnly("org.apache.logging.log4j:log4j-core:2.8.1")
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
    // Compile-only jars built for Java 21 (Hopline's 1.21.1 jar, FML) are fine to compile against:
    // the add-on itself targets Java 8 (Minecraft 1.12.2 and 1.16.5) and touches only version-independent API.
    disableAutoTargetJvm()
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_1_8
        freeCompilerArgs.add("-Xjdk-release=8")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 8
    options.compilerArgs.add("-Xlint:-options")
}

tasks.test {
    useJUnitPlatform()
}

/** The same tests as Minecraft 1.12.2 and 1.16.5 run the add-on: Java 8 and JNA 4.4.0. */
val testOld = tasks.register<Test>("testOld") {
    group = "verification"
    useJUnitPlatform()
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = oldJna + sourceSets.test.get().runtimeClasspath.filter { !it.name.startsWith("jna-") }
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(8) }
}
tasks.check { dependsOn(testOld) }

/** Metadata of the Forge 1.16.5 to 1.19.2 jar; `src/main` has the one for 1.20.1. */
val forge16: SourceSet by sourceSets.creating

tasks.withType<ProcessResources>().configureEach {
    val props = mapOf("version" to modVersion, "mod_id" to modId)
    inputs.properties(props)
    filesMatching(listOf("fabric.mod.json", "META-INF/neoforge.mods.toml", "META-INF/mods.toml", "mcmod.info")) { expand(props) }
}

/** 1.12.2 reads its texts from key=value files. */
val oldLanguages = tasks.register("oldLanguages") {
    val from = file("src/main/resources/assets/hopline_steam/lang")
    val out = layout.buildDirectory.dir("languages")
    inputs.dir(from)
    outputs.dir(out)
    doLast {
        for (file in from.listFiles().orEmpty().filter { it.extension == "json" }) {
            val texts = JsonSlurper().parse(file, "UTF-8") as Map<*, *>
            out.get().file("assets/hopline_steam/lang/${file.nameWithoutExtension}.lang").asFile.apply { parentFile.mkdirs() }
                .writeText(texts.entries.joinToString("\n", postfix = "\n") { (key, text) -> "$key=${text.toString().replace("\n", " ")}" })
        }
    }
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

// Forge before 1.20.1 has no recent Kotlin, so Hopline carries a relocated copy there, and this add-on carries its own.
// The two must not share a package (Java modules forbid it), but the one class that both sides see has to name
// Hopline's: it is relocated apart, first.
val bridgeForOldForge = tasks.register<ShadowJar>("bridgeForOldForge") {
    archiveClassifier = "bridge"
    destinationDirectory = layout.buildDirectory.dir("devlibs")
    configurations = emptyList()
    from(sourceSets.main.get().output) { include("dev/hopline/steam/bridge/**") }
    relocate("kotlin", "dev.hopline.shadow.kotlin")
}

fun oldForgeJar(name: String, classifier: String, extra: SourceSet, vararg without: String) = tasks.register<ShadowJar>(name) {
    group = "build"
    archiveClassifier = classifier
    configurations = listOf(shade)
    addMultiReleaseAttribute = false
    from(sourceSets.main.get().output) {
        exclude("pack.mcmeta", "fabric.mod.json", "META-INF/*.toml", "dev/hopline/steam/bridge/**", "dev/hopline/steam/fabric/**", "dev/hopline/steam/neoforge/**", *without)
    }
    from(bridgeForOldForge.map { zipTree(it.archiveFile) }) { include("dev/**") }
    from(extra.output)
    from("LICENSE", "THIRD_PARTY_NOTICES.md")
    relocate("kotlin", "dev.hopline.steam.shadow.kotlin")
    exclude("org/jetbrains/annotations/**", "org/intellij/**", "META-INF/*.kotlin_module", "**/*.kotlin_builtins", "META-INF/versions/**", "META-INF/maven/**")
    sourceSetsClassesDirs.from((sourceSets.main.get().output.classesDirs + extra.output.classesDirs).filter { it.exists() })
    minimize()
    doLast {
        // A call into Hopline with this add-on's own Kotlin types would only fail in the game
        ZipFile(archiveFile.get().asFile).use { jar ->
            val wrong = jar.entries().asSequence().filter { it.name.startsWith("dev/hopline/steam/") && it.name.endsWith(".class") && "/shadow/" !in it.name }
                .flatMap { entry -> callsIntoHopline(jar.getInputStream(entry).readBytes()).map { "${entry.name}: $it" } }
                .filter { "/shadow/" in it.substringAfter(": ") && "/bridge/" !in it }.toList()
            check(wrong.isEmpty()) { "Kotlin types cross into Hopline:\n" + wrong.joinToString("\n") }
            checkNotNull(jar.getEntry("dev/hopline/steam/bridge/CancellableTransport.class")) { "The bridge is missing" }
            check(jar.entries().asSequence().none { it.name.startsWith("kotlin/") }) { "Kotlin was not relocated" }
        }
    }
}

/** Every method of Hopline that [bytes] (a class) calls, with its parameter types. */
fun callsIntoHopline(bytes: ByteArray): List<String> {
    val found = ArrayList<String>()
    val api = org.objectweb.asm.Opcodes.ASM9
    org.objectweb.asm.ClassReader(bytes).accept(object : org.objectweb.asm.ClassVisitor(api) {
        override fun visitMethod(access: Int, name: String, desc: String, signature: String?, exceptions: Array<out String>?) =
            object : org.objectweb.asm.MethodVisitor(api) {
                override fun visitMethodInsn(opcode: Int, owner: String, method: String, descriptor: String, isInterface: Boolean) {
                    if (owner.startsWith("dev/hopline/api/")) found += "$owner.$method$descriptor"
                }
            }
    }, 0)
    return found
}

val forge16Jar = oldForgeJar("forge16Jar", "forge-1.16.5-1.19.2", forge16)
val forge12Jar = oldForgeJar("forge12Jar", "forge-1.12.2", forge12, "dev/hopline/steam/forge/**", "assets/**/*.json")
forge12Jar { from(oldLanguages) }

tasks.jar { enabled = false }
tasks.shadowJar { enabled = false }
tasks.assemble { dependsOn(fabricJar, neoforgeJar, forgeJar, forge16Jar, forge12Jar) }

// Publishing to Modrinth and CurseForge: `./gradlew publishMods`, one version per loader. Tokens come
// from MODRINTH_TOKEN / CURSEFORGE_TOKEN; without them (or without a project id) it is a dry run.
// The changelog comes from CHANGELOG.
val modrinthId = (findProperty("publish.modrinth") as String?).orEmpty()
val curseforgeId = (findProperty("publish.curseforge") as String?).orEmpty()
// CurseForge rejects a relation to a project it has not approved yet: -Pcurseforge.hopline=false leaves it out.
val curseforgeHopline = findProperty("curseforge.hopline") != "false"

// Minecraft versions Hopline 1.2.0 ships for, per loader (the add-on itself has no Minecraft code).
val fabricMcVersions = listOf("1.16.5", "1.18.2", "1.19.2", "1.20", "1.20.1", "1.21", "1.21.1", "1.21.11", "26.1.2", "26.2", "26.3", "26.4.1")
val neoforgeMcVersions = listOf("1.21", "1.21.1", "1.21.11", "26.1.2", "26.2", "26.3")
val forgeMcVersions = listOf("1.20.1")
val forge16McVersions = listOf("1.16.5", "1.18.2", "1.19.2")
val forge12McVersions = listOf("1.12.2")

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

    val forge16 = publishOptions {
        file = forge16Jar.flatMap { it.archiveFile }
        displayName = "Hopline Steam $modVersion (Forge 1.16.5-1.19.2)"
        version = "$modVersion+forge-1.16.5-1.19.2"
        modLoaders.add("forge")
    }
    val forge12 = publishOptions {
        file = forge12Jar.flatMap { it.archiveFile }
        displayName = "Hopline Steam $modVersion (Forge 1.12.2)"
        version = "$modVersion+forge-1.12.2"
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
        javaVersions.addAll(JavaVersion.VERSION_1_8, JavaVersion.VERSION_17, JavaVersion.VERSION_21, JavaVersion.VERSION_25)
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
    modrinth("modrinthForge16") {
        from(forge16.get())
        accessToken = providers.environmentVariable("MODRINTH_TOKEN")
        projectId = modrinthId
        minecraftVersions.addAll(forge16McVersions)
        requires("hopline")
    }
    curseforge("curseforgeForge16") {
        from(forge16.get())
        accessToken = providers.environmentVariable("CURSEFORGE_TOKEN")
        projectId = curseforgeId
        minecraftVersions.addAll(forge16McVersions)
        javaVersions.addAll(JavaVersion.VERSION_1_8, JavaVersion.VERSION_17)
        clientRequired = true
        serverRequired = false
        if (curseforgeHopline) requires("hopline")
    }
    modrinth("modrinthForge12") {
        from(forge12.get())
        accessToken = providers.environmentVariable("MODRINTH_TOKEN")
        projectId = modrinthId
        minecraftVersions.addAll(forge12McVersions)
        requires("hopline")
    }
    curseforge("curseforgeForge12") {
        from(forge12.get())
        accessToken = providers.environmentVariable("CURSEFORGE_TOKEN")
        projectId = curseforgeId
        minecraftVersions.addAll(forge12McVersions)
        javaVersions.addAll(JavaVersion.VERSION_1_8)
        clientRequired = true
        serverRequired = false
        if (curseforgeHopline) requires("hopline")
    }
}
