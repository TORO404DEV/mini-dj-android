import groovy.json.JsonSlurper
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

/* THE DJ IS MINI DJ'S. Its brain (core) and its page (public) are taken from that project, as they are, every time this one is built: from the
   folder beside this one (../mini-dj) or from MINIDJ_DIR. Nothing of it is copied into this repository: a change is made there, once.
   Its version is this app's too: 2.3.0 → 20300. */
val miniDj = file(System.getenv("MINIDJ_DIR") ?: rootProject.file("../mini-dj").path)
check(File(miniDj, "core/brain.js").isFile) { "Mini DJ is not at $miniDj. Put it beside this folder (git clone https://github.com/TORO404DEV/mini-dj.git) or say where it is in MINIDJ_DIR." }
val djVersion = (JsonSlurper().parse(File(miniDj, "package.json")) as Map<*, *>)["version"] as String
val djVersionCode = djVersion.substringBefore('-').split('.').map { it.toInt() }.let { (a, b, c) -> a * 10000 + b * 100 + c }

abstract class TakeMiniDj : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val core: DirectoryProperty
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val page: DirectoryProperty
    @get:OutputDirectory abstract val out: DirectoryProperty
    @get:Inject abstract val files: FileSystemOperations
    @TaskAction fun take() { files.sync { from(core) { into("dj/core") }; from(page) { into("dj/page") }; into(out) } }
}
androidComponents {
    onVariants { v ->
        val take = tasks.register<TakeMiniDj>("takeMiniDj" + v.name.replaceFirstChar { it.uppercase() }) { core.set(File(miniDj, "core")); page.set(File(miniDj, "public")) }
        v.sources.assets?.addGeneratedSourceDirectory(take, TakeMiniDj::out)
    }
}

/* the release key lives outside the project (MINIDJ_KEYSTORE, or android-tools/minidj-keystore.properties in the home folder): never committed */
val ks = Properties().apply {
    val f = file(System.getenv("MINIDJ_KEYSTORE") ?: (System.getProperty("user.home") + "/android-tools/minidj-keystore.properties"))
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "app.minidj"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "app.minidj"
        minSdk = 26
        targetSdk = 35
        versionCode = djVersionCode
        versionName = djVersion
    }
    signingConfigs {
        create("release") {
            if (ks.isNotEmpty()) { storeFile = file(ks.getProperty("storeFile")); storePassword = ks.getProperty("storePassword"); keyAlias = ks.getProperty("keyAlias"); keyPassword = ks.getProperty("keyPassword") }
        }
    }
    buildTypes { release { isMinifyEnabled = false; if (ks.isNotEmpty()) signingConfig = signingConfigs.getByName("release") } }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true   // NewPipe Extractor needs java.nio below API 33
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging { resources { excludes += setOf("META-INF/*.md", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES") } }
    testOptions {
        unitTests.all {
            it.maxParallelForks = 3
            it.systemProperty("minidj.dir", miniDj.path)
            it.inputs.dir(File(miniDj, "core")); it.inputs.dir(File(miniDj, "public")); it.inputs.dir(File(miniDj, "test"))
            it.testLogging { events("failed"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
        }
    }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

val quickjs = "1.1.4"
dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.4")
    implementation("io.github.dokar3:quickjs-kt-android:$quickjs")           // the JavaScript engine the brain runs in
    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.27.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.core:core-ktx:1.13.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
/* the tests run on the computer: the same engine, built for it */
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    resolutionStrategy.dependencySubstitution { substitute(module("io.github.dokar3:quickjs-kt-android")).using(module("io.github.dokar3:quickjs-kt-jvm:$quickjs")) }
}
