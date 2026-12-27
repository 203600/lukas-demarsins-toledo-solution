import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm") version "2.2.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
    id("org.jetbrains.compose") version "1.9.3"
}

val appName = providers.gradleProperty("appName").get()
// The parts of Java that go into the installer, next to the ones that Compose always adds.
// jdk.localedata has the Dutch and French names of days and months. jsoup needs java.net.http.
val javaParts = listOf("java.instrument", "java.management", "java.naming", "java.net.http", "jdk.localedata", "jdk.unsupported")
val appVersion = providers.gradleProperty("appVersion").get()

kotlin { jvmToolchain(21) }

tasks.processResources {
    val names = mapOf("appName" to appName, "appVersion" to appVersion)
    inputs.properties(names)
    filesMatching("app.properties") { expand(names) }
}

dependencies {
    // Always the Windows parts, also when another computer builds the app.
    implementation(compose.desktop.windows_x64)
    if (!System.getProperty("os.name").startsWith("Windows")) testRuntimeOnly(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    // Shows web pages with WebView2, the browser part that comes with Windows.
    implementation("org.eclipse.platform:org.eclipse.swt.win32.win32.x86_64:3.136.0") { isTransitive = false }
    // Encrypts the logins with the student's Windows account.
    implementation("net.java.dev.jna:jna-platform:5.18.1")
    implementation("com.vaadin.external.google:android-json:0.0.20131108.vaadin1")
    implementation("org.jsoup:jsoup:1.21.2")
    implementation("net.sf.biweekly:biweekly:0.6.8") {
        exclude(group = "com.fasterxml.jackson.core")
        exclude(group = "org.freemarker")
        exclude(group = "org.jsoup")
    }

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    testImplementation(compose.desktop.uiTestJUnit4)
}

tasks.test {
    // Where the tests leave their pictures of the screens.
    systemProperty("shots", layout.buildDirectory.dir("shots").get().asFile.path)
    // Only what the installed app has too, so that a missing part shows up here.
    jvmArgs("--limit-modules", (listOf("java.base", "java.desktop", "java.logging", "jdk.crypto.ec") + javaParts).joinToString(","))
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

compose.desktop {
    application {
        mainClass = "toledosolution.MainKt"
        jvmArgs += listOf("-Xmx512m")
        buildTypes.release.proguard { isEnabled = false }
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = appName
            packageVersion = appVersion
            description = appName
            vendor = appName
            modules(*javaParts.toTypedArray())
            windows {
                iconFile.set(file("src/main/packaging/icon.ico"))
                menu = true
                shortcut = true
                // No administrator needed.
                perUserInstall = true
                // Must stay the same, so that a new version replaces the old one.
                upgradeUuid = "7d0c1c2e-52c5-4a0b-9d5c-0a4e7c1f6b33"
            }
        }
    }
}
