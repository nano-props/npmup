plugins {
    application
}

repositories {
    mavenCentral()
    mavenLocal {
        content {
            includeModule("io.github.cbdyzj", "niui")
            includeModule("io.github.cbdyzj", "niui-icons")
        }
    }
}

dependencies {
    implementation("io.github.cbdyzj:niui:0.0.3")
    implementation("com.google.code.gson:gson:2.13.2")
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
}

tasks.processResources {
    from("assets/AppIcon.png") {
        into("npmup")
    }
}

application {
    mainClass = "npmup.Npmup"
    applicationDefaultJvmArgs = listOf("-XstartOnFirstThread", "--enable-native-access=ALL-UNNAMED")
}
