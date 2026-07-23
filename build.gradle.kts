import jdk.jfr.internal.JVM.include

plugins {
    java
    application
}

group = "org.voxelgame"
version = "1.0-SNAPSHOT"
rootProject.name = "voxelgame"
include(":common", ":client")

repositories {
    mavenCentral()
}

val jme3Version = "3.6.1-stable"

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    implementation("org.jmonkeyengine:jme3-core:${jme3Version}")
    implementation("org.jmonkeyengine:jme3-desktop:${jme3Version}")
    implementation("org.jmonkeyengine:jme3-effects:3.6.1-stable")
    runtimeOnly("org.jmonkeyengine:jme3-lwjgl3:${jme3Version}")
}

tasks.test {
    useJUnitPlatform()
}

application {
    mainClass.set("org.voxelgame.Main")
}