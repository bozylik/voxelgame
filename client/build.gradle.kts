plugins {
    id("java")
    application
}

repositories {
    mavenCentral()
}

application {
    mainClass.set("org.voxelgame.Main")
}

dependencies {
    implementation(project(":common"))
    implementation("org.jmonkeyengine:jme3-desktop:3.6.1-stable")
    implementation("org.jmonkeyengine:jme3-lwjgl3:3.6.1-stable")
    implementation("org.jmonkeyengine:jme3-plugins:3.6.1-stable")
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}