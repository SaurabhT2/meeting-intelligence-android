plugins {
    id("com.android.application") version "8.7.3" apply false
    id("com.android.library") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
}

val patchWhisperAutoLanguage = tasks.register("patchWhisperAutoLanguage") {
    val nativeBridge = layout.projectDirectory.file(
        "third_party/whisper.cpp/examples/whisper.android/lib/src/main/jni/whisper/jni.c"
    )
    doLast {
        val file = nativeBridge.asFile
        check(file.isFile) { "Whisper Android JNI source is missing. Clone with --recurse-submodules." }
        val source = file.readText()
        val englishOnly = "params.language = \"en\";"
        val autoDetect = "params.language = \"auto\";"
        when {
            source.contains(autoDetect) -> logger.lifecycle("Whisper JNI already enables automatic language detection.")
            source.contains(englishOnly) -> {
                file.writeText(source.replace(englishOnly, autoDetect))
                logger.lifecycle("Patched Whisper JNI to automatically detect spoken language.")
            }
            else -> error("Whisper JNI language setting changed upstream; review the patch before building.")
        }
    }
}

// ABIs to build natively; keep in sync with app/build.gradle.kts. Override with -PwhisperAbis=...
val whisperAbis = (providers.gradleProperty("whisperAbis").orNull ?: "arm64-v8a")
    .split(",").map { it.trim() }.filter { it.isNotEmpty() }

subprojects {
    if (name == "whisperlib") {
        // Configure only after the Android library plugin has created its dependency
        // configurations and Android extension. This avoids racing project evaluation.
        plugins.withId("com.android.library") {
            dependencies.add("implementation", "org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
            extensions.findByType(com.android.build.gradle.LibraryExtension::class.java)?.apply {
                // Set early for IDE/model consumers; upstream whisperlib declares NDK 25
                // later in its own build.gradle, so enforce the pinned NDK again after evaluation.
                ndkVersion = "28.0.13004108"
                afterEvaluate {
                    extensions.findByType(com.android.build.gradle.LibraryExtension::class.java)
                        ?.ndkVersion = "28.0.13004108"
                }
                defaultConfig {
                    // Build only the ABIs we ship (the library would otherwise build all of them).
                    ndk {
                        abiFilters.clear()
                        abiFilters.addAll(whisperAbis)
                    }
                    // Android 15+ devices may use 16 KB memory pages; Google Play requires
                    // native libraries to be aligned for them.
                    externalNativeBuild {
                        cmake {
                            // Align Whisper/GGML shared libraries for 16 KB pages. Disable GGML OpenMP:
                            // its bundled libomp.so is currently linked with 4 KB LOAD alignment.
                            // GGML CPU inference remains enabled; only OpenMP parallelism is disabled.
                            arguments(
                                "-DGGML_OPENMP=OFF",
                                "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384"
                            )
                        }
                    }
                }
            }
        }
    }
    tasks.configureEach {
        if (name.startsWith("configureCMake") || name.startsWith("buildCMake")) {
            dependsOn(rootProject.tasks.named("patchWhisperAutoLanguage"))
        }
    }
}

// Upstream whisperlib declares NDK 25.2.9519653 inside its own build.gradle.
// A subprojects/plugins.withId callback runs before that declaration, so an
// afterEvaluate callback registered there is not late enough. Enforce the
// toolchain only after every project has completed evaluation, before AGP
// configures the externalNativeBuild tasks.
gradle.projectsEvaluated {
    val whisperProject = project(":whisperlib")
    val android = whisperProject.extensions.findByType(
        com.android.build.gradle.LibraryExtension::class.java
    ) ?: error("Whisper Android library plugin was not configured.")

    android.ndkVersion = "28.0.13004108"
    logger.lifecycle(
        "Whisper native configuration: ndkVersion=${android.ndkVersion}, " +
            "abiFilters=${android.defaultConfig.ndk.abiFilters}"
    )

    val appAndroid = project(":app").extensions.findByType(
        com.android.build.gradle.AppExtension::class.java
    ) ?: error("Application Android plugin was not configured.")
    logger.lifecycle(
        "App native configuration: ndkVersion=${appAndroid.ndkVersion}, " +
            "abiFilters=${appAndroid.defaultConfig.ndk.abiFilters}"
    )
}
