import java.util.Properties

/** "1.2.3" -> 10203. Cada parte vai de 0 a 99; sufixos como "-beta" ou "+3.abc1234" são ignorados. */
fun versionCodeFrom(name: String): Int {
    val parts = name.substringBefore('-').substringBefore('+').split('.').map { it.toIntOrNull() ?: 0 }
    val (major, minor, patch) = (parts + listOf(0, 0, 0)).take(3)
    return maxOf(1, major * 10_000 + minor * 100 + patch)
}

/**
 * Versão a partir do `git describe --tags --long --dirty` (ex.: "v0.3.0-beta2-3-gad29c69"):
 * - commit com a tag: "0.3.0-beta2"
 * - commits depois da tag: "0.3.0-beta2+3.ad29c69"
 * - com alterações não commitadas: sufixo ".dirty"
 */
fun versionFromGitDescribe(describe: String): String? {
    val m = Regex("""^v(.+)-(\d+)-g([0-9a-f]+)(-dirty)?$""").find(describe.trim()) ?: return null
    val (base, count, hash, dirty) = m.destructured
    val build = buildList {
        if (count != "0") add("$count.$hash")
        if (dirty.isNotEmpty()) add("dirty")
    }
    return if (build.isEmpty()) base else "$base+${build.joinToString(".")}"
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.frigatecompanion"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.frigatecompanion"
        minSdk = 29
        targetSdk = 35
        // O workflow de release passa -PappVersionName=1.2.3 a partir da tag v1.2.3.
        // Nas builds locais a versão vem da última tag do Git, para a tela Ajustes mostrar a real.
        val gitVersion = providers.exec {
            commandLine("git", "describe", "--tags", "--long", "--dirty", "--match", "v[0-9]*")
            workingDir = rootDir
            isIgnoreExitValue = true
        }.standardOutput.asText.map { versionFromGitDescribe(it).orEmpty() }
        val appVersionName = providers.gradleProperty("appVersionName")
            .orElse(gitVersion.filter { it.isNotEmpty() })
            .getOrElse("0.0.0-dev")
        versionName = appVersionName
        versionCode = versionCodeFrom(appVersionName)
    }

    // Chave de release: vem de variáveis de ambiente (secrets do GitHub Actions)
    // ou do keystore.properties local, que nunca vai para o Git.
    val keystoreProps = Properties().apply {
        rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
    }
    fun signingValue(env: String, prop: String): String? =
        System.getenv(env)?.takeIf { it.isNotBlank() } ?: keystoreProps.getProperty(prop)
    val releaseStoreFile = signingValue("RELEASE_KEYSTORE_FILE", "storeFile")

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = signingValue("RELEASE_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signingValue("RELEASE_KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("RELEASE_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Sem chave de release configurada, assina com a de debug (só para testes locais).
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    // O idioma é escolhido dentro do app: todos os idiomas precisam estar no pacote.
    bundle {
        language {
            enableSplit = false
        }
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.rtsp)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.transformer)
    implementation(libs.media3.muxer)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.junit)
}
