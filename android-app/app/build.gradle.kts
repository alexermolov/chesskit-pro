plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.chesskit.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.chesskit.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.2.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Allow building a release APK without a configured keystore.
            // For Play Store builds create your own signing config.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    androidResources {
        // The app bundles the whole Stockfish engine set (up to ~200MB of
        // .nnue/.wasm files), so do not compress them again in the APK/AAB.
        noCompress += listOf("wasm", "nnue", "mp3")

        // AAPT2's default pattern contains `<dir>_*`, which silently drops
        // every directory starting with an underscore from the packaged
        // assets — including the whole Next.js `_next/` static tree, leaving
        // the WebView with a blank screen. Keep the rest of the defaults
        // (dot files, VCS metadata, temp files) but allow `_`-prefixed dirs.
        ignoreAssetsPattern =
            "!.svn:!.git:!.gitignore:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~"
    }
}

dependencies {
    // No external dependencies required: the app is a WebView shell
    // around the static Next.js export served from assets.
}

/**
 * Copies the static Next.js export of the web app (../out of the repo root)
 * into this module's assets so the WebView can serve it offline.
 *
 * Run `npm run build` in the web project first.
 *
 * This task is wired to preBuild, so every build automatically
 * picks up the latest web export.
 */
val importWebApp by tasks.registering(Copy::class) {
    val webProjectOut = rootProject.layout.projectDirectory.dir("../out")
    val webProjectLocales = rootProject.layout.projectDirectory.dir("../public/locales")

    onlyIf { webProjectOut.asFile.exists() }

    // Remove the previous export to avoid stale files (keep .gitkeep).
    doFirst {
        val target = file("src/main/assets/web")
        target.mkdirs()
        target.listFiles()
            ?.filter { it.name != ".gitkeep" }
            ?.forEach { it.deleteRecursively() }
    }

    from(webProjectOut) {
        // public/locales is already copied into out/ by the Next.js export;
        // it is copied explicitly below, so skip it here to avoid duplicates.
        exclude("locales/**")
    }
    // Locale files are copied explicitly as well, mirroring the Electron flow.
    from(webProjectLocales) {
        into("locales")
    }
    into(layout.projectDirectory.dir("src/main/assets/web"))
}

tasks.named("preBuild") {
    dependsOn(importWebApp)
}
