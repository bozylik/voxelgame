plugins {
    id("java")
    id("application")
}

repositories {
    mavenCentral()
}

application {
    mainClass.set("org.voxelgame.GameServer")
}

dependencies {
    implementation(project(":common"))
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}