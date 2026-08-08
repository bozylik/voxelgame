plugins {
    id("java")
}

group = "org.voxelgame"
version = "1.0-SNAPSHOT"

subprojects {
    apply(plugin = "java")

    group = "org.voxelgame"
    version = "1.0-SNAPSHOT"

    repositories {
        mavenCentral()
    }

    java {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

