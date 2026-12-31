plugins {
    application
}

version = providers.fileContents(layout.projectDirectory.file("VERSION")).asText.get().trim()

repositories {
    mavenCentral()
}

dependencies {
    implementation("io.github.cbdyzj:niui:0.0.7")
    implementation("com.google.code.gson:gson:2.13.2")
    implementation("org.jspecify:jspecify:1.0.1")
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

tasks.processResources {
    from("VERSION") {
        into("npmup")
    }
}

application {
    mainClass = "npmup.Npmup"
    applicationDefaultJvmArgs = listOf("-XstartOnFirstThread", "--enable-native-access=ALL-UNNAMED")
}
