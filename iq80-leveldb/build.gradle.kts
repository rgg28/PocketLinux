plugins {
    id("java-library")
}

// Compiles the vendored iq80 LevelDB fork's leveldb-api and leveldb modules.
val upstream = layout.projectDirectory.dir("upstream")

sourceSets {
    named("main") {
        java.setSrcDirs(
            listOf(
                upstream.dir("leveldb-api/src/main/java"),
                upstream.dir("leveldb/src/main/java"),
            ),
        )
        resources.setSrcDirs(listOf(upstream.dir("leveldb/src/main/resources")))
    }
    named("test") {
        java.setSrcDirs(emptyList<String>())
        resources.setSrcDirs(emptyList<String>())
    }
}

gradle.taskGraph.whenReady {
    if (!upstream.file("leveldb/src/main/java/org/iq80/leveldb/impl/DbImpl.java").asFile.exists()) {
        throw GradleException(
            "Vendored LevelDB source is missing. Run tools/prepare-vendored-dependencies.sh before Gradle.",
        )
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(8)
}

dependencies {
    compileOnly("com.google.guava:guava:19.0")
    compileOnly(project(":snappy-java"))
    compileOnly("org.iq80.snappy:snappy:0.4")
}
