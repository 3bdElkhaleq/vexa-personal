import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

val osName = System.getProperty("os.name").lowercase()
val nativeClassifier = when {
    osName.contains("win") -> "windows-x86_64"
    osName.contains("mac") -> "macosx-arm64"
    else -> "linux-x86_64"
}
val javacvVersion = "1.5.12"

val slimOnnx = tasks.register<Jar>("slimOnnx") {
    archiveFileName.set("onnxruntime-win-slim.jar")
    val src = configurations.detachedConfiguration(dependencies.create("com.microsoft.onnxruntime:onnxruntime:1.20.0"))
    from({ src.files.map { zipTree(it) } }) {
        exclude("ai/onnxruntime/native/linux-*/**", "ai/onnxruntime/native/osx-*/**", "**/*.pdb", "**/*.dSYM/**")
    }
}

dependencies {
    // All the YouTube Music, lyrics, queue and stream logic: the same module the phone app runs.
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    implementation(compose.material3)

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:5.3.2")

    // The shared module compiles against these and expects the application to supply them.
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.26.3")
    implementation("com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996")
    implementation("org.mozilla:rhino:1.8.1")
    implementation("org.mozilla:rhino-engine:1.8.1")
    implementation("com.google.protobuf:protobuf-javalite:4.35.0")
    implementation("org.jsoup:jsoup:1.22.2")
    implementation("com.google.code.findbugs:jsr305:3.0.2")
    // Only the phone-side beat/vocal trackers use ONNX; desktop does not run them, so it is compile-only (saves ~90 MB).
    compileOnly("com.microsoft.onnxruntime:onnxruntime:1.20.0")
    // Runtime copy for Auto Mix, repacked to keep only the Windows x64 DLLs: the stock jar carries
    // Linux/macOS libraries and a 300 MB debug-symbol file the app never loads.
    implementation(files(slimOnnx.flatMap { it.archiveFile }))

    // Audio decoding: ffmpeg decodes whatever format YouTube serves (Opus, AAC, FLAC).
    // Embedded Chromium for the Google sign-in window.
    implementation("me.friwi:jcefmaven:146.0.10")

    implementation("org.bytedeco:javacv:$javacvVersion")
    implementation("org.bytedeco:javacpp:$javacvVersion")
    implementation("org.bytedeco:ffmpeg:7.1.1-$javacvVersion")
    runtimeOnly("org.bytedeco:javacpp:$javacvVersion:$nativeClassifier")
    runtimeOnly("org.bytedeco:ffmpeg:7.1.1-$javacvVersion:$nativeClassifier")
}

compose.desktop {
    application {
        mainClass = "bitchord.desktop.MainKt"
        jvmArgs += listOf(
            "-Xmx1g", "-Dfile.encoding=UTF-8",
            "--add-opens=java.desktop/sun.awt=ALL-UNNAMED",
            "--add-opens=java.desktop/java.awt.peer=ALL-UNNAMED",
            "--add-opens=java.desktop/sun.awt.windows=ALL-UNNAMED",
            "--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED",
        )
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Vexa"
            packageVersion = "1.0.0"
            description = "Vexa for Windows"
            vendor = "Vexa"
            modules("java.base","java.desktop","java.logging","java.net.http","java.sql","java.naming","java.management","java.scripting","java.prefs","java.xml","jdk.unsupported","jdk.crypto.ec","jdk.crypto.cryptoki")
            windows {
                menuGroup = "Vexa"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                iconFile.set(project.file("src/main/resources/icon.ico"))
                upgradeUuid = "b3f2c1a4-6d57-4c0e-9a31-7e0d5b1c2f48"
            }
        }
    }
}

// The JDK ships a ~8 MB compiler symbol table that no runtime ever reads; drop it from the bundled runtime.
tasks.matching { it.name == "createRuntimeImage" }.configureEach {
    doLast {
        outputs.files.forEach { out -> out.walkTopDown().filter { it.name == "ct.sym" || it.name == "src.zip" }.forEach { it.delete() } }
    }
}
