plugins {
    id("java")
    id("application")
    id("org.javamodularity.moduleplugin") version "1.8.12"
}

group = "org.voxelgame"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    // Root project dependencies (if any)
}

application {
    mainClass.set("org.voxelgame.Main")
    mainModule.set("org.voxelgame.client")
}

java {
    modularity.inferModulePath.set(true)
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "org.javamodularity.moduleplugin")

    group = "org.voxelgame"
    version = "1.0-SNAPSHOT"

    repositories {
        mavenCentral()
    }

    dependencies {
        implementation(platform("org.jmonkeyengine:bom:3.6.1-stable"))
        implementation("org.slf4j:slf4j-api:2.0.9")
    }

    java {
        modularity.inferModulePath.set(true)
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.compilerArgs << "-Xlint:unchecked" << "-Xlint:deprecation"
}
