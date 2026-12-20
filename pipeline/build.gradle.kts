// The data pipeline: reads the OSRS Wiki (Bucket API), joins items to their stats and writes the dataset the plugin bundles.
// Run it from the repo root:  gradlew -p pipeline run --args="build"   (add --refresh to ignore the 7-day cache)
plugins {
    kotlin("jvm") version "2.0.21"
    kotlin("plugin.serialization") version "2.0.21"
    application
}

repositories { mavenCentral() }

// OneDrive locks files while it syncs them, which breaks Gradle: build outside it when the repo lives there.
System.getenv("LOCALAPPDATA")?.takeIf { "OneDrive" in projectDir.absolutePath }?.let {
    layout.buildDirectory.set(File(it, "gear-advisor-build/pipeline"))
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    testImplementation(kotlin("test"))
}

application { mainClass.set("gearadvisor.pipeline.MainKt") }

tasks.named<JavaExec>("run") {
    workingDir = rootDir.parentFile   // paths are relative to the repo root
    maxHeapSize = "256m"
    systemProperty("gearadvisor.cache", layout.buildDirectory.dir("wiki-cache").get().asFile.path)
}

tasks.test { useJUnitPlatform() }
