plugins {
    id("kotlin")
}

java {
    sourceCompatibility = Constants.JAVA_VERSION
    targetCompatibility = Constants.JAVA_VERSION
}

dependencies {
    testImplementation(libs.bundles.unitTesting)
    testImplementation(libs.coroutinesCore)
    testRuntimeOnly(libs.junit5Engine)
    testRuntimeOnly(libs.junitPlatformLauncher)
}

tasks.withType<Test> {
    useJUnitPlatform()
}
