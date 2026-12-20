// The data pipeline: reads the OSRS Wiki (Bucket API), joins items to their stats and writes data/dataset.json.
// Run it with:  gradlew :pipeline:run --args="build"   (add --refresh to ignore the 7-day response cache)
plugins {
    kotlin("jvm") version "2.0.21"
    kotlin("plugin.serialization") version "2.0.21"
    application
}

repositories { mavenCentral() }

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    testImplementation(kotlin("test"))
}

application { mainClass.set("gearadvisor.pipeline.MainKt") }

tasks.named<JavaExec>("run") {
    workingDir = rootDir          // paths like data/dataset.json are relative to the repo root
    maxHeapSize = "256m"
}

tasks.test { useJUnitPlatform() }
