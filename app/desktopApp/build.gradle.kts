import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val appVersion = "2.1.0"

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutines.swing)

    testImplementation(libs.kotlin.test)
}

tasks.withType<Jar>().configureEach {
    manifest {
        attributes["Implementation-Version"] = appVersion
    }
}

compose.desktop {
    application {
        mainClass = "io.whowrites.desktop.MainKt"
        jvmArgs += listOf("-Dwhowrites.version=$appVersion")

        nativeDistributions {
            targetFormats(
                TargetFormat.Deb,
                TargetFormat.Rpm,
                TargetFormat.AppImage,
                TargetFormat.Msi,
                TargetFormat.Exe,
            )
            packageName = "WhoWrites"
            packageVersion = appVersion
            description = "WhatsApp typing and ghost-message monitor"
            vendor = "Who Writes"
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))

            modules(
                "java.desktop",
                "java.instrument",
                "java.logging",
                "java.management",
                "java.naming",
                "jdk.crypto.ec",
                "jdk.unsupported",
            )

            linux {
                iconFile.set(project.layout.projectDirectory.file("resources/linux/who-writes.png"))
                menuGroup = "Network"
                appCategory = "Network"
                shortcut = true
            }

            windows {
                iconFile.set(project.layout.projectDirectory.file("resources/windows/who-writes.ico"))
                menuGroup = "Who Writes"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "9a4c1d7e-3c82-4e4b-9e87-5b4a7d6c2f10"
            }
        }
    }
}
