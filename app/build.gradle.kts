plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlinx.serialization)

    alias(libs.plugins.gms) apply false
    alias(libs.plugins.crashlytics) apply false
}

// 空文件也会被 exists() 算作存在，导致 Firebase gms 插件解析空 JSON 失败
val hasGoogleServices = file("google-services.json")
    .takeIf { it.exists() && it.length() > 0 } != null
val gitHash = try {
    val headFile = rootProject.file(".git/HEAD")
    val content = headFile.readText().trim()
    val sha = if (content.startsWith("ref: ")) {
        val ref = content.removePrefix("ref: ").trim()
        rootProject.file(".git/$ref").readText().trim()
    } else content
    sha.take(7)
} catch (e: Exception) {
    "0000000"
}
// versionCode 必须递增才能覆盖安装：优先取 CI 传入的 tag 末尾数字，其次本地提交数
// 配置阶段不能启动外部进程（Gradle 9 配置缓存直接判失败），
// 所以不调 git，改为读手动维护的文本文件：发版前改 app/version-code.txt。
val gitCount = System.getenv("ECHO_VERSION_CODE")?.trim()?.toIntOrNull()
    ?: file("version-code.txt").takeIf { it.exists() }
        ?.readText()?.trim()?.toIntOrNull()
    ?: 1
val version = "3.0.$gitCount"

android {
    namespace = "dev.brahmkshatriya.echo"
    // 本地 IDE 注入的 acslogger.aar 按 API 37 编译，低于它 checkDebugAarMetadata 会失败；
    // 云编译没有该 aar，而官方 SDK 源尚未发布 android-37，因此 CI 传 36
    compileSdk = System.getenv("ECHO_COMPILE_SDK")?.toIntOrNull() ?: 37

    defaultConfig {
        applicationId = "dev.brahmkshatriya.echo"
        minSdk = 24
        targetSdk = 36
        versionCode = gitCount
        versionName = "v${version}_$gitHash($gitCount)"
        ndk {
            // 只编本机 ABI（aarch64 = arm64-v8a）：libjamesdsp 85 个 C 文件
            // 每多一个架构就多一份内存峰值，手机上只跑 arm64，其余全裁掉
            abiFilters.clear()
            abiFilters += "arm64-v8a"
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
        }
        create("nightly") {
            initWith(getByName("release"))
            applicationIdSuffix = ".nightly"
            resValue("string", "app_name", "Echo Nightly")
        }
        create("stable") {
            initWith(getByName("release"))
        }
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    // HiFi 音质处理：libjamesdsp + JNI 桥（app/src/main/cpp/）
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "4.1.2"
        }
    }

    androidResources {
        @Suppress("UnstableApiUsage")
        generateLocaleConfig = true
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":common"))
    implementation(libs.kotlin.reflect)
    implementation(libs.bundles.androidx)
    implementation(libs.material)
    implementation(libs.bundles.paging)
    implementation(libs.filekache)
    implementation(libs.bundles.room)
    ksp(libs.room.compiler)
    implementation(libs.bundles.koin)
    implementation(libs.bundles.media3)
    implementation(libs.bundles.coil)

    implementation(libs.pikolo)
    implementation(libs.fadingedgelayout)
    implementation(libs.fastscroll)
    implementation(libs.kenburnsview)
    implementation(libs.nestedscrollwebview)
    implementation(libs.acsbendi.webview)

    if (!hasGoogleServices) return@dependencies
    implementation(libs.bundles.firebase)
}

if (hasGoogleServices) {
    apply(plugin = libs.plugins.gms.get().pluginId)
    apply(plugin = libs.plugins.crashlytics.get().pluginId)
}