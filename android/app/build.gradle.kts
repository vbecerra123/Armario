import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

// Datos públicos de Supabase: viven en local.properties (que no se sube a Git) y llegan a la app por BuildConfig.
val propiedadesLocales = Properties().apply {
  val archivo = rootProject.file("local.properties")
  if (archivo.exists()) archivo.inputStream().use { load(it) }
}
fun propiedadLocal(nombre: String): String =
  propiedadesLocales.getProperty(nombre)?.trim().takeUnless { it.isNullOrEmpty() }
    ?: throw GradleException("Falta $nombre en local.properties (cópialo de Armario/docs/config.js).")

android {
  namespace = "com.vbecerra.armarioia"
  // Compose 2026.12 pide compilar contra Android 37.1 o más; 37.2 es la última estable.
  compileSdk {
    version = release(37) { minorApiLevel = 2 }
  }
  defaultConfig {
    applicationId = "com.vbecerra.armarioia"
    minSdk = 26
    targetSdk = 37
    versionCode = 1
    versionName = "1.0"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    buildConfigField("String", "SUPABASE_URL", "\"${propiedadLocal("SUPABASE_URL")}\"")
    buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"${propiedadLocal("SUPABASE_PUBLISHABLE_KEY")}\"")
  }

  // Llave de firma: vive FUERA del repositorio (~/.armario/firma.properties apunta al .jks).
  // Sin ese archivo, la APK release sale sin firmar (no rompe el build de quien clone el repo).
  val firma = Properties().apply {
    val archivo = File(System.getProperty("user.home"), ".armario/firma.properties")
    if (archivo.exists()) archivo.inputStream().use { load(it) }
  }
  signingConfigs {
    if (firma.getProperty("storeFile") != null) {
      create("release") {
        storeFile = File(firma.getProperty("storeFile"))
        storePassword = firma.getProperty("storePassword")
        keyAlias = firma.getProperty("keyAlias")
        keyPassword = firma.getProperty("keyPassword")
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfigs.findByName("release")?.let { signingConfig = it }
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

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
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

  // Pantalla de inicio mientras carga la sesión
  implementation(libs.androidx.core.splashscreen)

  // Supabase (la sesión se guarda sola en el teléfono) + motor HTTP de Ktor
  implementation(platform(libs.supabase.bom))
  implementation(libs.supabase.auth)
  implementation(libs.supabase.postgrest)
  implementation(libs.supabase.storage)
  implementation(libs.ktor.client.okhttp)

  // Fotos: Coil 3 para mostrarlas (URLs firmadas) y ExifInterface para respetar la orientación
  implementation(libs.coil.compose)
  implementation(libs.coil.network.okhttp)
  implementation(libs.androidx.exifinterface)

  // Foto de catálogo: ML Kit separa la prenda del fondo (el modelo llega por Google Play services)
  implementation(libs.mlkit.segmentacion)

  // Autorización bajo demanda para leer Google Calendar
  implementation(libs.play.services.auth)

  // Preferencias del teléfono ("Mejorar foto automáticamente")
  implementation(libs.androidx.datastore.preferences)

  // Widget de Hoy (Glance) y aviso de la mañana (WorkManager)
  implementation(libs.androidx.glance.appwidget)
  implementation(libs.androidx.glance.material3)
  implementation(libs.androidx.work.runtime.ktx)
}
