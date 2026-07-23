plugins {
    id("java")
    id("org.javamodularity.moduleplugin") version "1.8.12" apply false
}

group = "org.voxelgame"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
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
    options.compilerArgs.addAll(listOf("-Xlint:unchecked", "-Xlint:deprecation"))
}
