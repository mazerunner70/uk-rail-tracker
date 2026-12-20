plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
}

// The shared board fixture folder (C4) lives outside android/, so there is one copy on disk.
// The tests read it through this system property (AC5.9.2); nothing is copied by Gradle.
tasks.test {
    systemProperty(
        "board.contract.dir",
        rootProject.projectDir.resolve("../contract/board").canonicalPath,
    )
    // The property is part of the test's inputs, so a change to the fixture reruns the tests.
    inputs.dir(rootProject.projectDir.resolve("../contract/board"))
}
