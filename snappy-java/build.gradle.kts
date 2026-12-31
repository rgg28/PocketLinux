plugins {
    id("java-library")
}

// Vendored Java sources; Android native sources are built by the app's externalNativeBuild.
val upstream = layout.projectDirectory.dir("upstream")

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

sourceSets {
    named("main") {
        java {
            setSrcDirs(listOf(upstream.dir("src/main/java")))
            exclude("org/xerial/snappy/SnappyBundleActivator.java")
        }
        resources {
            setSrcDirs(listOf(upstream.dir("src/main/resources")))
            exclude("org/xerial/snappy/native/**")
        }
    }
    named("test") {
        java.setSrcDirs(emptyList<String>())
        resources.setSrcDirs(emptyList<String>())
    }
}

val desktopNatives by tasks.registering(Jar::class) {
    archiveClassifier.set("desktop-natives")
    from(upstream.dir("src/main/resources")) {
        include("org/xerial/snappy/native/**")
        exclude("org/xerial/snappy/native/Linux/android-*/**")
    }
}

configurations.create("desktopNatives") {
    isCanBeConsumed = true
    isCanBeResolved = false
}

artifacts {
    add("desktopNatives", desktopNatives)
}

gradle.taskGraph.whenReady {
    if (!upstream.file("src/main/java/org/xerial/snappy/Snappy.java").asFile.exists()) {
        throw GradleException(
            "Vendored Snappy-Java source is missing. Run tools/prepare-vendored-dependencies.sh before Gradle.",
        )
    }
}
