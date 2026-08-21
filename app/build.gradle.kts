import java.io.File
import java.util.zip.ZipFile
import org.gradle.api.GradleException

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "theeclecticdomain.lvarchiveplayer"
    compileSdk = 36


    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    defaultConfig {
        applicationId = "theeclecticdomain.lvarchiveplayer"
        minSdk = 23
        targetSdk = 36
        versionCode = 2
        versionName = "Alpha0.0.1"

        // Wider install compatibility for older/lower-end devices.
        // Android 6.0+ still supports native multidex, and recent AndroidX dependencies
        // are generally not reliable below API 23.
        multiDexEnabled = true
        vectorDrawables {
            useSupportLibrary = true
        }
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // Extract native libraries instead of relying on direct-from-APK loading.
        // This is less storage-efficient, but more forgiving on older/low-end devices
        // and native SQLite builds.
        jniLibs {
            useLegacyPackaging = true
        }
    }
    // IMPORTANT: our prebuilt SQLite database is shipped as an asset (catalog.db).
    // Keep it uncompressed so the bytes are copied 1:1 at runtime.
    androidResources {
        noCompress += listOf("db")
    }

    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
    }
}


val requiredSqliteAar = layout.projectDirectory.file("libs/sqlite-android-3530200.aar").asFile
val requiredCatalogDb = layout.projectDirectory.file("src/main/assets/catalog.db").asFile
val requiredBookTextDb = layout.projectDirectory.file("src/main/assets/book_text.db").asFile
val minimumProductionCatalogDbBytes = 1L * 1024L * 1024L
val minimumSqliteAarBytes = 1L * 1024L * 1024L
val allowTinyCatalogDbAssetProperty = providers.gradleProperty("lvArchivePlayer.allowTinyCatalogDbAsset")

fun File.hasPrefix(expected: ByteArray): Boolean {
    if (!isFile || length() < expected.size) return false
    return inputStream().use { input ->
        val actual = ByteArray(expected.size)
        input.read(actual) == expected.size && actual.contentEquals(expected)
    }
}

fun File.hasZipHeader(): Boolean =
    hasPrefix(byteArrayOf('P'.code.toByte(), 'K'.code.toByte()))

fun File.nativeAbisInAar(): Set<String> {
    if (!isFile || !hasZipHeader()) return emptySet()
    return try {
        ZipFile(this).use { zip ->
            zip.entries().asSequence()
                .map { it.name }
                .mapNotNull { name ->
                    Regex("^(?:jni|libs)/([^/]+)/lib[^/]+\\.so$").find(name)?.groupValues?.getOrNull(1)
                }
                .toSet()
        }
    } catch (_: Exception) {
        emptySet()
    }
}

fun File.hasSqliteHeader(): Boolean =
    hasPrefix("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII))

fun formattedBytes(file: File): String = "%,d bytes".format(file.length())

fun MutableList<String>.requireExistingFile(file: File, label: String, copyInstruction: String) {
    if (!file.isFile) {
        add("$label is missing: ${file.path}\n  Fix: $copyInstruction")
    }
}

val verifyRequiredLocalArtifacts = tasks.register("verifyRequiredLocalArtifacts") {
    group = "verification"
    description = "Fails early when required local SQLite AAR and production catalog databases are missing or invalid."
    inputs.files(requiredSqliteAar, requiredCatalogDb, requiredBookTextDb)

    doLast {
        val failures = mutableListOf<String>()
        val allowTinyCatalogDbAsset = allowTinyCatalogDbAssetProperty.orNull?.equals("true", ignoreCase = true) == true

        failures.requireExistingFile(
            file = requiredSqliteAar,
            label = "Required SQLite AAR",
            copyInstruction = "copy sqlite-android-3530200.aar into app/libs/."
        )
        failures.requireExistingFile(
            file = requiredCatalogDb,
            label = "Production LibriVox catalog database",
            copyInstruction = "copy your generated production catalog.db into app/src/main/assets/."
        )
        failures.requireExistingFile(
            file = requiredBookTextDb,
            label = "Production Book Text database",
            copyInstruction = "copy your generated production book_text.db into app/src/main/assets/."
        )

        if (requiredSqliteAar.isFile) {
            if (requiredSqliteAar.length() < minimumSqliteAarBytes) {
                failures.add(
                    "Required SQLite AAR looks too small: ${requiredSqliteAar.path} (${formattedBytes(requiredSqliteAar)}).\n" +
                        "  Fix: replace it with the real sqlite-android-3530200.aar."
                )
            }
            if (!requiredSqliteAar.hasZipHeader()) {
                failures.add(
                    "Required SQLite AAR is not a valid AAR/ZIP file: ${requiredSqliteAar.path}.\n" +
                        "  Fix: replace it with the real sqlite-android-3530200.aar."
                )
            } else {
                val nativeAbis = requiredSqliteAar.nativeAbisInAar()
                val requiredPhoneAbis = setOf("arm64-v8a", "armeabi-v7a")
                val missingPhoneAbis = requiredPhoneAbis - nativeAbis
                if (missingPhoneAbis.isNotEmpty()) {
                    failures.add(
                        "Required SQLite AAR is missing phone ABI(s): ${missingPhoneAbis.joinToString()}\n" +
                            "  Found native ABI(s): ${nativeAbis.sorted().joinToString().ifBlank { "none" }}\n" +
                            "  Fix: use a sqlite-android-3530200.aar that contains both arm64-v8a and armeabi-v7a.\n" +
                            "  Without armeabi-v7a, many older/lower-end 32-bit Android devices fail to install with NO_MATCHING_ABIS."
                    )
                }
            }
        }

        if (requiredCatalogDb.isFile) {
            if (!requiredCatalogDb.hasSqliteHeader()) {
                failures.add(
                    "Production LibriVox catalog database is not a valid SQLite database: ${requiredCatalogDb.path}.\n" +
                        "  Fix: replace it with the generated production catalog.db."
                )
            }
            if (!allowTinyCatalogDbAsset && requiredCatalogDb.length() < minimumProductionCatalogDbBytes) {
                failures.add(
                    "Production LibriVox catalog database still looks like a placeholder/test asset: ${requiredCatalogDb.path} (${formattedBytes(requiredCatalogDb)}).\n" +
                        "  Fix: replace it with the generated production catalog.db."
                )
            }
        }

        if (requiredBookTextDb.isFile && !requiredBookTextDb.hasSqliteHeader()) {
            failures.add(
                "Book Text database is not a valid SQLite database: ${requiredBookTextDb.path}.\n" +
                    "  Fix: replace it with the generated production book_text.db."
            )
        }

        if (failures.isNotEmpty()) {
            throw GradleException(
                """
                Missing or invalid required local artifacts.

                ${failures.joinToString(separator = "\n\n") { "- $it" }}

                The production catalog databases are intentionally kept outside normal Git history.
                Copy the release database assets into app/src/main/assets/ before building.
                For temporary catalog-only development, the production catalog size check can be bypassed with:
                  ./gradlew <task> -PlvArchivePlayer.allowTinyCatalogDbAsset=true
                """.trimIndent()
            )
        }
    }
}

tasks.matching { it.name == "preBuild" || it.name == "check" }.configureEach {
    dependsOn(verifyRequiredLocalArtifacts)
}

dependencies {
    val media3Version = "1.9.2"

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")

    // Compose: use BOM to keep artifacts on a compatible, modern set.
    implementation(platform("androidx.compose:compose-bom:2026.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Media3 (ExoPlayer)
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-session:$media3Version")
    implementation("androidx.media3:media3-common:$media3Version")
    implementation("androidx.media3:media3-cast:$media3Version")

    // WorkManager for background downloads. Local read-along indexing is intentionally disabled in v1.
    implementation("androidx.work:work-runtime-ktx:2.11.1")

    // Structured user data and settings storage
    val roomVersion = "2.8.4"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")
    implementation("androidx.datastore:datastore-preferences:1.2.1")

    // Cover thumbnails (Compose)
    implementation("io.coil-kt:coil-compose:2.6.0")

    // JSON parsing
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")


    // Readium EPUB reader
    implementation("org.readium.kotlin-toolkit:readium-shared:3.1.2")
    implementation("org.readium.kotlin-toolkit:readium-streamer:3.1.2")
    implementation("org.readium.kotlin-toolkit:readium-navigator:3.1.2")

    // Bundled SQLite runtime with FTS5 support.
    // Put the official AAR here before building: app/libs/sqlite-android-3530200.aar
    implementation(files("libs/sqlite-android-3530200.aar"))


    testImplementation("junit:junit:4.13.2")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.02.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.room:room-testing:$roomVersion")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
}

