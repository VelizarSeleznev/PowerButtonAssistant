import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use(::load)
    }
}

fun stringBuildConfig(name: String, fallback: String = ""): String {
    val envName = name
        .replace(Regex("([a-z])([A-Z])"), "$1_$2")
        .uppercase()
        .replace('.', '_')
    val value = (localProperties.getProperty(name) ?: System.getenv(envName) ?: fallback)
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
    return "\"$value\""
}

android {
    namespace = "com.example.powerbuttonassistant"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.example.powerbuttonassistant"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
      compose = true
      aidl = false
      buildConfig = true
      shaders = false
    }

    defaultConfig {
        buildConfigField(
            "String",
            "HERMES_BASE_URL",
            stringBuildConfig("hermes.baseUrl", "http://100.71.63.12:8642/v1/chat/completions")
        )
        buildConfigField("String", "HERMES_API_KEY", stringBuildConfig("hermes.apiKey"))
        buildConfigField("String", "HERMES_PROFILE", stringBuildConfig("hermes.profile", "velizard"))
        buildConfigField("String", "TELEGRAM_BOT_TOKEN", stringBuildConfig("telegram.botToken"))
        buildConfigField("String", "TELEGRAM_CHAT_ID", stringBuildConfig("telegram.chatId"))
    }

    packaging {
      resources {
        excludes += "/META-INF/{AL2.0,LGPL2.1}"
      }
    }
}

val avatarPackageJson = rootProject.file("web-avatar/package.json")
val avatarNodeModules = rootProject.file("web-avatar/node_modules")
val avatarDist = rootProject.file("web-avatar/dist")
val avatarAssets = project.file("src/main/assets/avatar")

val installAvatarRenderer by tasks.registering(Exec::class) {
    inputs.file(avatarPackageJson)
    outputs.dir(avatarNodeModules)
    workingDir = rootProject.file("web-avatar")
    commandLine("npm", "install")
}

val buildAvatarRenderer by tasks.registering(Exec::class) {
    dependsOn(installAvatarRenderer)
    inputs.dir(rootProject.file("web-avatar/src"))
    inputs.file(rootProject.file("web-avatar/index.html"))
    inputs.file(rootProject.file("web-avatar/vite.config.js"))
    inputs.file(avatarPackageJson)
    outputs.dir(avatarDist)
    workingDir = rootProject.file("web-avatar")
    commandLine("npm", "run", "build")
}

val copyAvatarRenderer by tasks.registering(Copy::class) {
    dependsOn(buildAvatarRenderer)
    from(avatarDist)
    into(avatarAssets)
}

tasks.named("preBuild") {
    dependsOn(copyAvatarRenderer)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
}
