// Private RuneLite plugin. Not for the Plugin Hub.
//   gradlew :plugin:run        starts a developer RuneLite client with Gear Advisor loaded
//   gradlew :plugin:clientJar  builds plugin/build/libs/gear-advisor-client.jar (client + plugin); only build it when you
//                              want to launch, it is large. Pass -PjarName=other.jar while RuneLite has the jar open.
import java.util.zip.GZIPOutputStream

plugins { java }

repositories {
    mavenLocal()
    maven {
        url = uri("https://repo.runelite.net")
        content { includeGroupByRegex("net\\.runelite.*") }
    }
    mavenCentral()
}

val runeLiteVersion = "latest.release"

dependencies {
    // Everything the plugin uses at runtime (Gson, Guice, slf4j, Swing) ships with RuneLite: no extra jars.
    compileOnly("net.runelite:client:$runeLiteVersion")

    testImplementation("net.runelite:client:$runeLiteVersion")
    testImplementation("net.runelite:jshell:$runeLiteVersion")
    testImplementation("junit:junit:4.13.2")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(11)
}

// Bundle the dataset gzipped: data/dataset.json -> com/gearadvisor/dataset.json.gz inside the jar.
val generatedRes = layout.buildDirectory.dir("generated-resources")
val packDataset by tasks.registering {
    val src = rootProject.file("data/dataset.json")
    val out = generatedRes.map { it.file("com/gearadvisor/dataset.json.gz") }
    inputs.file(src)
    outputs.file(out)
    doLast {
        val f = out.get().asFile
        f.parentFile.mkdirs()
        GZIPOutputStream(f.outputStream()).use { gz -> src.inputStream().use { it.copyTo(gz) } }
    }
}
sourceSets.main { resources.srcDir(generatedRes) }
tasks.processResources { dependsOn(packDataset) }

tasks.test {
    maxHeapSize = "512m"
    testLogging { showStandardStreams = true }
}

val launcher = "com.gearadvisor.GearAdvisorLauncher"

tasks.register<JavaExec>("run") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set(launcher)
    jvmArgs("-ea")
    args("--developer-mode")
}

tasks.register<Jar>("clientJar") {
    dependsOn(configurations.testRuntimeClasspath)
    manifest { attributes("Main-Class" to launcher, "Multi-Release" to true) }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(sourceSets.main.get().output)
    from(sourceSets.test.get().output)
    from({ configurations.testRuntimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) } })
    exclude("META-INF/INDEX.LIST", "META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "**/module-info.class")
    archiveFileName.set(providers.gradleProperty("jarName").orElse("gear-advisor-client.jar"))
}
