import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Properties
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("com.jaredsburrows.license")
}

android {
    namespace = "com.v2ray.ang"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.v2ray.ang"
        minSdk = 24
        targetSdk = 37
        versionCode = 760
        versionName = "2.4.0"

        val abiFilterList = (properties["ABI_FILTERS"] as? String)?.split(';')
        splits {
            abi {
                isEnable = true
                reset()
                if (!abiFilterList.isNullOrEmpty()) {
                    include(*abiFilterList.toTypedArray())
                } else {
                    include(
                        "arm64-v8a",
                        "armeabi-v7a",
                        "x86_64",
                        "x86"
                    )
                }
                isUniversalApk = abiFilterList.isNullOrEmpty()
            }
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

    flavorDimensions.add("distribution")
    productFlavors {
        create("fdroid") {
            dimension = "distribution"
            applicationIdSuffix = ".fdroid"
            buildConfigField("String", "DISTRIBUTION", "\"F-Droid\"")
        }
        create("playstore") {
            dimension = "distribution"
            buildConfigField("String", "DISTRIBUTION", "\"Play Store\"")
        }
    }

    sourceSets {
        getByName("main") {
            jniLibs.srcDirs("libs")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    applicationVariants.all {
        val variant = this
        val isFdroid = variant.productFlavors.any { it.name == "fdroid" }
        if (isFdroid) {
            val versionCodes =
                mapOf(
                    "armeabi-v7a" to 2, "arm64-v8a" to 1, "x86" to 4, "x86_64" to 3, "universal" to 0
                )

            variant.outputs
                .map { it as com.android.build.gradle.internal.api.ApkVariantOutputImpl }
                .forEach { output ->
                    val abi = output.getFilter("ABI") ?: "universal"
                    output.outputFileName = "v2rayNG_${variant.versionName}-fdroid_${abi}.apk"
                    if (versionCodes.containsKey(abi)) {
                        output.versionCodeOverride =
                            (100 * variant.versionCode + versionCodes[abi]!!).plus(5000000)
                    } else {
                        return@forEach
                    }
                }
        } else {
            val versionCodes =
                mapOf("armeabi-v7a" to 4, "arm64-v8a" to 4, "x86" to 4, "x86_64" to 4, "universal" to 4)

            variant.outputs
                .map { it as com.android.build.gradle.internal.api.ApkVariantOutputImpl }
                .forEach { output ->
                    val abi = if (output.getFilter("ABI") != null)
                        output.getFilter("ABI")
                    else
                        "universal"

                    output.outputFileName = "v2rayNG_${variant.versionName}_${abi}.apk"
                    if (versionCodes.containsKey(abi)) {
                        output.versionCodeOverride =
                            (1000000 * versionCodes[abi]!!).plus(variant.versionCode)
                    } else {
                        return@forEach
                    }
                }
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf(
            "en",
            "zh-rCN",
            "zh-rTW",
            "vi",
            "ru",
            "fa",
            "ar",
            "az",
            "bn",
            "bqi-rIR"
        )
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    testOptions {
        unitTests.all {
            it.useJUnitPlatform()
            // Treat Jupiter discovery warnings as failures: JUnit 4 failed on an invalid @Test
            // method, such as one that returns a value, while Jupiter only warns and skips it.
            // The key is @API(status = EXPERIMENTAL) in JUnit 6; after a JUnit upgrade, check
            // that a temporary `@Test fun probe() = 1` still fails the unit test task.
            it.systemProperty("junit.platform.discovery.issue.severity.critical", "WARNING")
        }
    }

}

// --- Shared provisioning helpers (dependency tasks below) ---

/** Repository root: the :app project directory is <repo>/V2rayNG/app. */
val repoRootDir: File = layout.projectDirectory.asFile.parentFile.parentFile

/** Pinned NDK version (the AmneziaWG submodule's settings.gradle.kts pins the same). */
val pinnedNdkVersion = "26.1.10909125"

/**
 * Android SDK directory, in priority order: $ANDROID_HOME, $ANDROID_SDK_ROOT,
 * `sdk.dir` from local.properties, then the per-OS default SDK location.
 *
 * local.properties is written by Android Studio at the *project root*
 * (V2rayNG/), not inside the :app module directory — looking only in the
 * module directory (the previous behavior) missed it whenever the
 * environment variables were unset, which is the normal Android Studio
 * case. The file is parsed as a real properties file so its escaped
 * Windows paths (sdk.dir=C\:\\Users\\...) decode correctly.
 */
fun resolveSdkDir(): File? {
    val env = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
    if (!env.isNullOrBlank() && File(env).isDirectory) return File(env)
    val projectDir = layout.projectDirectory.asFile
    val localPropsFiles = listOf(
        projectDir.resolve("local.properties"),
        projectDir.parentFile.resolve("local.properties"),
        repoRootDir.resolve("local.properties"),
    )
    for (propsFile in localPropsFiles) {
        if (!propsFile.isFile) continue
        val sdkDir = try {
            val props = Properties()
            propsFile.inputStream().use { props.load(it) }
            props.getProperty("sdk.dir")?.trim()
        } catch (e: Exception) {
            null
        }
        if (!sdkDir.isNullOrBlank() && File(sdkDir).isDirectory) return File(sdkDir)
    }
    val home = System.getProperty("user.home").orEmpty()
    val os = System.getProperty("os.name").lowercase()
    val defaults = when {
        os.contains("win") -> listOfNotNull(
            System.getenv("LOCALAPPDATA")?.let { "$it/Android/Sdk" },
            "$home/AppData/Local/Android/Sdk",
        )
        os.contains("mac") -> listOf("$home/Library/Android/sdk")
        else -> listOf("$home/Android/Sdk", "$home/Android/sdk")
    }
    return defaults.map { File(it) }.firstOrNull { it.isDirectory }
}

/**
 * A directory only counts as an NDK when it really contains the NDK tools:
 * the `ndk-build` entry point (at the NDK root or under `build/`, layout
 * varies by NDK release), the `source.properties` package marker, or the
 * LLVM toolchain that every real NDK ships. Path segments are chained with
 * separate `resolve()` calls rather than embedded in one child string, so
 * Windows path handling never sees a mixed-separator child path.
 */
fun isValidNdkDir(dir: File): Boolean {
    if (!dir.isDirectory) return false
    val buildDir = dir.resolve("build")
    val hasNdkBuild = dir.resolve("ndk-build").isFile ||
        dir.resolve("ndk-build.cmd").isFile ||
        buildDir.resolve("ndk-build").isFile ||
        buildDir.resolve("ndk-build.cmd").isFile
    if (hasNdkBuild) return true
    if (dir.resolve("source.properties").isFile) return true
    return dir.resolve("toolchains").resolve("llvm").resolve("prebuilt").isDirectory
}

/** Side-by-side NDK versions installed under <sdk>/ndk (for diagnostics). */
fun installedNdkVersions(sdk: File?): List<String> =
    sdk?.resolve("ndk")?.listFiles()
        ?.filter { it.isDirectory }?.map { it.name }?.sorted()
        .orEmpty()

/**
 * NDK directory for native builds, in priority order: the pinned
 * side-by-side NDK (<sdk>/ndk/26.1.10909125) whenever it is installed —
 * so native builds receive exactly the pinned toolchain even if
 * $NDK_HOME happens to point at a different NDK — then a valid
 * $NDK_HOME (an explicit user setting), then the legacy
 * <sdk>/ndk-bundle layout. Any other side-by-side version is
 * deliberately NOT selected silently — the pinned version is what the
 * AmneziaWG submodule itself builds with, and picking a different one
 * would trade a clear error for an untested toolchain.
 */
fun resolveNdkDir(): File? {
    val sdk = resolveSdkDir()
    if (sdk != null) {
        val pinned = sdk.resolve("ndk").resolve(pinnedNdkVersion)
        if (isValidNdkDir(pinned)) return pinned
    }
    val env = System.getenv("NDK_HOME")
    if (!env.isNullOrBlank() && isValidNdkDir(File(env))) return File(env)
    if (sdk != null) {
        val legacy = sdk.resolve("ndk-bundle")
        if (isValidNdkDir(legacy)) return legacy
    }
    return null
}

/** Packaged ABIs, honoring the same ABI_FILTERS override as the android block. */
fun packagedAbis(): List<String> =
    providers.gradleProperty("ABI_FILTERS").orNull
        ?.split(';')?.filter { it.isNotBlank() }
        ?: listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

/** Git Bash executable on Windows (needed to run compile-hevtun.sh), when findable. */
fun findGitBash(): File? {
    System.getenv("PATH").orEmpty().split(File.pathSeparator)
        .map { File(it, "bash.exe") }.firstOrNull { it.isFile }
        ?.let { return it }
    return listOf(
        "C:/Program Files/Git/bin/bash.exe",
        "C:/Program Files/Git/usr/bin/bash.exe",
        "C:/Program Files (x86)/Git/bin/bash.exe",
    ).map { File(it) }.firstOrNull { it.isFile }
}

/** Major version from a `java.version` string ("25.0.4" -> 25, "17.0.9" -> 17, "1.8.0_292" -> 8). */
fun javaMajorVersion(version: String?): Int? {
    val parts = version?.trim()?.split('.', '_', '-')?.mapNotNull { it.toIntOrNull() }
        ?: return null
    if (parts.isEmpty()) return null
    return if (parts[0] == 1 && parts.size > 1) parts[1] else parts[0]
}

/** Major JDK version from a JDK home's `release` file, when readable. */
fun jdkMajorVersion(jdkHome: File): Int? {
    val release = jdkHome.resolve("release")
    if (!release.isFile) return null
    return try {
        release.readLines().firstOrNull { it.startsWith("JAVA_VERSION=") }
            ?.substringAfter('=')
            ?.trim()
            ?.trim('"')
            ?.let { javaMajorVersion(it) }
    } catch (e: Exception) {
        null
    }
}

/**
 * A JDK home usable for the nested AmneziaWG Gradle 8.13 build: it must
 * contain a `java` binary and be JDK 17-24. Gradle 8.13 cannot run on
 * JDK 25+ (JDK 25 support arrived in Gradle 9.0), while AGP 8.13.0
 * requires JDK 17+.
 */
fun isCompatibleJdkHome(jdkHome: File): Boolean {
    if (!jdkHome.isDirectory) return false
    val hasJava = jdkHome.resolve("bin/java").isFile || jdkHome.resolve("bin/java.exe").isFile
    if (!hasJava) return false
    val major = jdkMajorVersion(jdkHome) ?: return false
    return major in 17..24
}

/**
 * A JDK 17-24 home for the nested AmneziaWG Gradle 8.13 build, when one can
 * be located. Searches, in order: this daemon's own JVM (the common case,
 * when it is JDK 17-24), the Android Studio bundled JBR (JDK 17 or 21,
 * present whenever Android Studio is installed), the JAVA_HOME environment
 * variable, then common JDK install locations. Each candidate is validated
 * by its `release` file, so a JDK 25 installation is never selected.
 */
fun findCompatibleJdk(): File? {
    val candidates = mutableListOf<File>()
    System.getProperty("java.home")?.takeIf { it.isNotBlank() }?.let { candidates += File(it) }
    val os = System.getProperty("os.name").lowercase()
    if (os.contains("win")) {
        candidates += File("C:/Program Files/Android/Android Studio/jbr")
        System.getenv("ProgramFiles")?.let { candidates += File(it, "Android/Android Studio/jbr") }
        candidates += File("C:/Program Files (x86)/Android/Android Studio/jbr")
    } else if (os.contains("mac")) {
        candidates += File("/Applications/Android Studio.app/Contents/jbr/Contents/Home")
    } else {
        candidates += File("/opt/android-studio/jbr")
        candidates += File("/usr/local/android-studio/jbr")
    }
    System.getenv("JAVA_HOME")?.takeIf { it.isNotBlank() }?.let { candidates += File(it) }
    if (os.contains("win")) {
        val programFiles = System.getenv("ProgramFiles") ?: "C:/Program Files"
        listOf("Java", "Eclipse Adoptium", "Microsoft", "Zulu", "Amazon Corretto", "BellSoft")
            .forEach { vendor ->
                File(programFiles, vendor).listFiles()
                    ?.filter { it.isDirectory }
                    ?.forEach { candidates += it }
            }
    }
    return candidates.firstOrNull { isCompatibleJdkHome(it) }
}

// Automatic HEV native-library provisioning.
//
// compile-hevtun.sh (repository root) builds libhev-socks5-tunnel.so and
// libhevsockstun.so from the pinned hev-socks5-tunnel submodule with
// ndk-build and stages them into V2rayNG/app/libs/<abi>/ itself. This task
// runs that script automatically when any staged library is missing, so a
// fresh clone no longer needs a manual script run; existing staged
// libraries are reused untouched. It uses the same script and staging as
// before — no part of the HEV implementation changes.
val hevLibsDir = layout.projectDirectory.dir("libs")
fun hevLibsPresent(): Boolean = packagedAbis().all { abi ->
    hevLibsDir.file("$abi/libhev-socks5-tunnel.so").asFile.isFile &&
        hevLibsDir.file("$abi/libhevsockstun.so").asFile.isFile
}

val buildHevJniLibs by tasks.registering(Exec::class) {
    description = "Builds and stages the HEV native libraries via compile-hevtun.sh when missing."
    onlyIf { !hevLibsPresent() }
    workingDir(repoRootDir)
    val isWindows = System.getProperty("os.name").lowercase().contains("win")
    isIgnoreExitValue = true
    doFirst {
        val hevDir = repoRootDir.resolve("hev-socks5-tunnel")
        check(hevDir.listFiles()?.isNotEmpty() == true) {
            "hev-socks5-tunnel submodule not found or empty at $hevDir. " +
                "Clone with submodules: git clone --recurse-submodules, or run " +
                "git submodule update --init --recursive."
        }
        val ndk = resolveNdkDir() ?: run {
            val sdk = resolveSdkDir()
            val found = installedNdkVersions(sdk)
            val pinnedPresent = found.contains(pinnedNdkVersion)
            throw GradleException(
                "Android NDK $pinnedNdkVersion not found. Searched: \$NDK_HOME, " +
                    "<sdk>/ndk/$pinnedNdkVersion and <sdk>/ndk-bundle" +
                    (if (sdk != null) " under SDK at $sdk" else " (no Android SDK directory could be resolved)") +
                    (if (pinnedPresent) {
                        ". A $pinnedNdkVersion directory exists under <sdk>/ndk but " +
                            "does not contain the NDK tools (ndk-build / " +
                            "source.properties / LLVM toolchain); the installation " +
                            "may be incomplete."
                    } else if (found.isNotEmpty()) {
                        ". NDK version(s) found under <sdk>/ndk but not used: $found"
                    } else {
                        ""
                    }) +
                    ". Install the pinned NDK once via Android Studio > SDK Manager > " +
                    "SDK Tools > NDK (Side by side) $pinnedNdkVersion, or from a terminal: " +
                    "sdkmanager \"ndk;$pinnedNdkVersion\" (accept the SDK licenses when " +
                    "prompted; Gradle cannot accept them for you). No manual native " +
                    "build or copying is needed once the pinned NDK exists."
            )
        }
        environment("NDK_HOME", ndk.absolutePath.replace('\\', '/'))
        if (isWindows) {
            val bash = findGitBash() ?: throw GradleException(
                "Git Bash (bash.exe) not found. Building the HEV native libraries on " +
                    "Windows runs compile-hevtun.sh through Git Bash; install Git for " +
                    "Windows (https://git-scm.com/download/win) or add bash.exe to PATH. " +
                    "No manual native build or copying is needed afterwards."
            )
            commandLine(bash.absolutePath, "compile-hevtun.sh")
        } else {
            commandLine("bash", "compile-hevtun.sh")
        }
    }
    doLast {
        if (!hevLibsPresent()) {
            throw GradleException(
                "HEV native build did not stage libhev-socks5-tunnel.so / " +
                    "libhevsockstun.so for ABI(s) ${packagedAbis()} under " +
                    "${hevLibsDir.asFile}. See the compile-hevtun.sh output above for " +
                    "the underlying ndk-build error."
            )
        }
        logger.lifecycle("HEV native libraries staged under ${hevLibsDir.asFile}")
    }
}

// Packaging guard: TProxyService loads "hev-socks5-tunnel" via JNI at runtime.
// If libhev-socks5-tunnel.so is missing from app/libs/<abi>/, the APK still builds
// but crashes on Connect with UnsatisfiedLinkError (observed on a real device).
// Fail APK packaging with an actionable message instead of shipping a broken APK.
// Unit tests and other non-packaging tasks are not affected.
val verifyHevJniLibs by tasks.registering {
    description = "Verifies libhev-socks5-tunnel.so exists for every packaged ABI."
    // Generation always runs (and self-skips when up to date) before verification.
    dependsOn(buildHevJniLibs)
    doLast {
        val libsDir = layout.projectDirectory.dir("libs")
        val missing = packagedAbis().filter { abi ->
            !libsDir.file("$abi/libhev-socks5-tunnel.so").asFile.isFile
        }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Missing libhev-socks5-tunnel.so for ABI(s) $missing under " +
                    "app/libs/<abi>/. The buildHevJniLibs Gradle task builds and " +
                    "stages them automatically via compile-hevtun.sh (requires the " +
                    "hev-socks5-tunnel submodule, an installed Android NDK, and on " +
                    "Windows Git Bash); see its error output above for the missing " +
                    "prerequisite. No manual copying is required."
            )
        }
    }
}
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("NativeLibs") }
    .configureEach { dependsOn(verifyHevJniLibs) }

// Automatic libv2ray.aar provisioning.
//
// The Xray core ships as libs/libv2ray.aar (consumed by the fileTree
// dependency below). It used to be copied by hand after every fresh clone,
// and without it compilation fails with unresolved `go.Seq` / `libv2ray.*`
// references. This task mirrors the official v2rayNG GitHub Actions step
// ("Download libv2ray" in .github/workflows/build.yml): it fetches the
// official AndroidLibXrayLite release AAR. The version is pinned to the tag
// of the AndroidLibXrayLite submodule (b5a3770 = v26.11.9); when the
// submodule is ever bumped, update this pin to its new tag. The download
// runs once (skipped when the file already exists, e.g. in CI where the
// workflow step provides it) and is verified to be a real ZIP/AAR before
// being installed, so a failed download never leaves a corrupt file behind.
val libv2rayVersion = "v26.11.9"
val libv2rayDownloadUrl =
    "https://github.com/2dust/AndroidLibXrayLite/releases/download/$libv2rayVersion/libv2ray.aar"
// Destination is always resolved relative to this Gradle project directory
// (V2rayNG/app), never from any absolute local path.
val libv2rayAarFile = layout.projectDirectory.file("libs/libv2ray.aar")

/**
 * A file only counts as a usable libv2ray.aar when it is a real, readable ZIP
 * archive with the entries an Android library must have. This prevents a
 * truncated or corrupt leftover from being mistaken for a valid download.
 */
fun isValidLibv2rayAar(file: File): Boolean {
    if (!file.isFile || file.length() < 1_000_000) return false
    return try {
        ZipFile(file).use { zip ->
            zip.getEntry("AndroidManifest.xml") != null && zip.getEntry("classes.jar") != null
        }
    } catch (e: Exception) {
        false
    }
}

val downloadLibv2ray by tasks.registering {
    description = "Downloads the pinned official libv2ray.aar ($libv2rayVersion) into app/libs."
    outputs.file(libv2rayAarFile)
    // Subsequent builds skip the download entirely when the AAR is valid.
    outputs.upToDateWhen { isValidLibv2rayAar(libv2rayAarFile.asFile) }
    doLast {
        val target = libv2rayAarFile.asFile
        if (isValidLibv2rayAar(target)) {
            logger.lifecycle("libv2ray.aar $libv2rayVersion already present and valid at $target; skipping download.")
            return@doLast
        }
        target.parentFile.mkdirs()
        val temp = File(target.parentFile, "libv2ray.aar.download")
        temp.delete()
        // NOTE: never write java.net.URL fully-qualified in a Gradle Kotlin
        // DSL script: `java` resolves to the java plugin extension accessor
        // there and fails sync with "Unresolved reference: net". Use the
        // imports at the top of this script instead.
        val url = URL(libv2rayDownloadUrl)
        try {
            val connection = url.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = true
            connection.connectTimeout = 30_000
            connection.readTimeout = 120_000
            connection.setRequestProperty("User-Agent", "v2rayNG-Gradle")
            connection.inputStream.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            check(isValidLibv2rayAar(temp)) {
                "downloaded file is not a valid AAR/ZIP (${temp.length()} bytes)"
            }
            // Install only the fully downloaded, validated file; the
            // destination is never touched by a partial download.
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            check(isValidLibv2rayAar(target)) { "installed file failed validation" }
            logger.lifecycle("Downloaded libv2ray.aar $libv2rayVersion (${target.length()} bytes) to $target")
        } catch (e: Exception) {
            temp.delete()
            throw GradleException(
                "Failed to download libv2ray.aar from $libv2rayDownloadUrl to $target. " +
                    "Check your internet connection and run the Gradle sync/build again. " +
                    "No manual download or copying is required once the download succeeds.",
                e
            )
        }
    }
}
tasks.named("preBuild") { dependsOn(downloadLibv2ray) }

// Automatic AmneziaWG tunnel AAR provisioning.
//
// The WireGuard section compiles against libs/amneziawg-tunnel.aar, which is
// built from the pinned amneziawg-android submodule (there is no official
// downloadable AAR, and none may be substituted). Without it, compilation
// fails with unresolved org.amnezia.awg.* references in WireGuardEngine and
// cascading type-inference errors in its callers. This task builds the AAR
// with the submodule's own Gradle wrapper the first time it is needed and
// skips itself while a valid AAR is present. No Go installation is required:
// the submodule's own build (tunnel/tools/libwg-go/Makefile) downloads its
// pinned Go toolchain (GO_VERSION there) into the Gradle cache and builds
// amneziawg-go with it. Real prerequisites: the submodule checkout, Android
// SDK platform 36 and NDK 26.1.10909125 (the versions the submodule itself
// pins in its settings.gradle.kts; AGP can auto-download them when SDK
// licenses are accepted), and internet access for that one-time Go
// toolchain download.
val awgAarFile = layout.projectDirectory.file("libs/amneziawg-tunnel.aar")
// The submodule lives at the repository root; the :app project directory is
// <repo>/V2rayNG/app, so two levels up.
val awgSubmoduleDir = layout.projectDirectory.asFile.parentFile.parentFile.resolve("amneziawg-android")
val awgBuiltAar = awgSubmoduleDir.resolve("tunnel/build/outputs/aar/tunnel-release.aar")

fun isValidAwgAar(file: File): Boolean {
    if (!file.isFile || file.length() < 100_000) return false
    return try {
        ZipFile(file).use { zip ->
            zip.getEntry("classes.jar") != null &&
                zip.entries().asSequence().any { it.name.startsWith("jni/") && it.name.endsWith(".so") }
        }
    } catch (e: Exception) {
        false
    }
}

val buildAwgTunnelAar by tasks.registering(Exec::class) {
    description = "Builds libs/amneziawg-tunnel.aar from the pinned amneziawg-android submodule."
    outputs.file(awgAarFile)
    outputs.upToDateWhen { isValidAwgAar(awgAarFile.asFile) }
    onlyIf { !isValidAwgAar(awgAarFile.asFile) }
    workingDir(awgSubmoduleDir)
    val isWindows = System.getProperty("os.name").lowercase().contains("win")
    isIgnoreExitValue = true
    doFirst {
        check(
            awgSubmoduleDir.resolve("tunnel/build.gradle.kts").isFile &&
                awgSubmoduleDir.resolve("gradlew").isFile
        ) {
            "amneziawg-android submodule not found (or incomplete) at $awgSubmoduleDir. " +
                "Clone with submodules: git clone --recurse-submodules, or run " +
                "git submodule update --init --recursive."
        }
        // The pinned submodule ships ONLY the Unix `gradlew` script — there is
        // no gradlew.bat in the upstream repository (verified in its git
        // index), so invoking `gradlew.bat` through cmd fails on Windows with
        // "'gradlew.bat' is not recognized as an internal or external
        // command". The wrapper script is therefore run through a shell on
        // every OS: sh elsewhere, Git Bash on Windows (the same prerequisite
        // the HEV build already needs). Output is captured into a log file
        // inside the command itself, so a failure can be reported precisely
        // (below) instead of surfacing as a bare non-zero exit value.
        if (isWindows) {
            val bash = findGitBash() ?: throw GradleException(
                "Git Bash (bash.exe) not found. The AmneziaWG submodule ships only " +
                    "the Unix gradlew script (no gradlew.bat), which Windows cannot " +
                    "run directly; install Git for Windows " +
                    "(https://git-scm.com/download/win) or add bash.exe to PATH. " +
                    "No manual AAR build or copying is needed afterwards."
            )
            // `bash ./gradlew` (not `./gradlew`): a Windows checkout may not
            // carry the script's executable bit, and Git Bash honors it.
            commandLine(
                bash.absolutePath, "-c",
                "bash ./gradlew :tunnel:assembleRelease > awg-build-task.log 2>&1",
            )
        } else {
            commandLine(
                "sh", "-c",
                "./gradlew :tunnel:assembleRelease > awg-build-task.log 2>&1",
            )
        }
        // Environment for the nested Gradle process. Exec inherits this
        // process's environment, but two values are pinned explicitly:
        // - JAVA_HOME: a JDK 17-24 home for the nested Gradle 8.13 process.
        //   The pinned submodule uses Gradle 8.13, which cannot run on
        //   JDK 25+ (JDK 25 support arrived in Gradle 9.0): on JDK 25.0.4
        //   the nested build fails during configuration with the bare
        //   version string ("What went wrong: 25.0.4"). This project's
        //   daemon (Gradle 9.8.2) may itself run on JDK 25, so the
        //   daemon's JVM is only reused when it is JDK 17-24; otherwise a
        //   compatible JDK is located (Android Studio JBR, JAVA_HOME,
        //   common install locations). The Unix gradlew script dies with
        //   "JAVA_HOME is not set and no 'java' command could be found"
        //   when neither JAVA_HOME nor a PATH java reaches the Git
        //   Bash/sh child, and it converts this Windows path via cygpath
        //   on MSYS.
        // - ANDROID_HOME: the SDK resolved here, when the environment does
        //   not already provide one, so the submodule build uses the same
        //   SDK as this project (its settings pin SDK platform 36 / NDK
        //   26.1.10909125, which AGP resolves from this SDK). No Go check
        //   belongs here: the submodule's libwg-go Makefile downloads its
        //   pinned Go toolchain itself.
        val nestedJavaHome = findCompatibleJdk()?.absolutePath ?: throw GradleException(
            "No JDK 17-24 found for the AmneziaWG submodule build. The pinned " +
                "amneziawg-android submodule uses Gradle 8.13, which cannot run " +
                "on JDK 25+ (this project's Gradle 9.8.2 daemon may run on " +
                "JDK 25, but the nested Gradle 8.13 build cannot; it fails " +
                "with the bare JDK version string, e.g. \"25.0.4\"). Install " +
                "JDK 17 or 21 (Android Studio's bundled JBR qualifies), or " +
                "set JAVA_HOME to a JDK 17-24 installation, then rebuild. " +
                "No manual AAR build or copying is needed afterwards."
        )
        environment("JAVA_HOME", nestedJavaHome)
        if (System.getenv("ANDROID_HOME") == null && System.getenv("ANDROID_SDK_ROOT") == null) {
            val sdkDir = resolveSdkDir()
            if (sdkDir != null) {
                environment("ANDROID_HOME", sdkDir.absolutePath)
            }
        }
    }
    doLast {
        val taskLog = awgSubmoduleDir.resolve("awg-build-task.log")
        val logTail = if (taskLog.isFile) {
            taskLog.readLines().takeLast(40).joinToString("\n")
        } else {
            "(no build log produced)"
        }
        if (!isValidAwgAar(awgBuiltAar)) {
            throw GradleException(
                "AmneziaWG tunnel build failed; no valid AAR at $awgBuiltAar. " +
                    "Last lines of the submodule build:\n$logTail"
            )
        }
        logger.lifecycle("AmneziaWG submodule build log tail:\n${logTail.lines().takeLast(5).joinToString("\n")}")
        awgAarFile.asFile.parentFile.mkdirs()
        awgBuiltAar.copyTo(awgAarFile.asFile, overwrite = true)
        logger.lifecycle("Installed AmneziaWG tunnel AAR built from pinned submodule to ${awgAarFile.asFile}")
    }
}
tasks.named("preBuild") { dependsOn(buildAwgTunnelAar) }

// Same packaging-guard idea for the AmneziaWG tunnel: the WireGuard section's
// engine classes live in libs/amneziawg-tunnel.aar (built from the pinned
// amneziawg-android submodule). Without it the compile errors are obscure;
// fail packaging with the exact remediation instead.
val verifyAwgTunnelAar by tasks.registering {
    description = "Verifies the AmneziaWG tunnel AAR exists in app/libs."
    // Generation always runs (and self-skips when valid) before verification,
    // so verifying can never fail merely because generation had not run yet.
    dependsOn(buildAwgTunnelAar)
    doLast {
        if (!layout.projectDirectory.file("libs/amneziawg-tunnel.aar").asFile.isFile) {
            throw GradleException(
                "Missing libs/amneziawg-tunnel.aar. It is normally built automatically " +
                    "by the buildAwgTunnelAar Gradle task from the pinned amneziawg-android " +
                    "submodule (requires the submodule checkout, Android SDK platform 36 " +
                    "and NDK 26.1.10909125; its Go toolchain is downloaded automatically " +
                    "by the submodule build). See docs/HARDVPN_BUILD.md."
            )
        }
    }
}
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("NativeLibs") }
    .configureEach { dependsOn(verifyAwgTunnelAar) }

dependencies {
    // Core Libraries
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))

    // AmneziaWG tunnel AAR (libs/amneziawg-tunnel.aar, built from the pinned
    // amneziawg-android submodule — see docs/HARDVPN_BUILD.md) is a flat-file
    // dependency, so its own Maven dependencies are declared here explicitly.
    implementation("androidx.annotation:annotation:1.7.1")
    implementation("androidx.collection:collection:1.4.0")

    // AndroidX Core Libraries
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)

    // Compose Libraries
    implementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coil.compose)

    debugImplementation(libs.androidx.compose.ui.tooling)

    // Data and Storage Libraries
    implementation(libs.mmkv.static)
    implementation(libs.gson)
    implementation(libs.okhttp)

    // Reactive and Utility Libraries
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)

    // QR Code: CameraX + ZXing
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.compose)
    implementation(libs.core) // zxing core

    // AndroidX Lifecycle and Architecture Components
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.runtime.ktx)

    // Background Task Libraries
    implementation(libs.work.runtime.ktx)
    implementation(libs.work.multiprocess)

    // Reorderable list
    implementation(libs.reorderable)

    // Testing Libraries
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    testImplementation(libs.mockito.core)
    testImplementation(libs.mockito.kotlin)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
}
