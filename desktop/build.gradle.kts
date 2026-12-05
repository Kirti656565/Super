import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":engine"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.drewnoakes:metadata-extractor:2.19.0")
    testImplementation(kotlin("test"))
}

tasks.test { useJUnitPlatform() }

compose.desktop {
    application {
        mainClass = "com.jinda.photostudio.MainKt"
        jvmArgs += listOf("-Xmx3g")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "JINDA Photo Studio"
            packageVersion = "1.0.0"
            description = "Professional photo editor"
            vendor = "JINDA"
            includeAllModules = true
            windows {
                menuGroup = "JINDA Photo Studio"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "6f7d9c1e-3a52-4b8e-9d2a-1c5e7a0b4f31"
            }
        }
    }
}

tasks.test {
    systemProperty("jinda.shots", System.getProperty("jinda.shots") ?: layout.buildDirectory.dir("shots").get().asFile.path)
    jvmArgs("-Xmx2g", "-Djava.awt.headless=true")
}
