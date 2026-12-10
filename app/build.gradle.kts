import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// release 签名凭据只从 local.properties 读取：该文件已被 .gitignore 忽略，绝不入库
val localProperties = Properties().apply {
    val localPropsFile = rootProject.file("local.properties")
    if (localPropsFile.exists()) {
        localPropsFile.inputStream().use { load(it) }
    }
}

// 凭据读取优先级：环境变量 → -P 属性 → local.properties。
// CI 用环境变量传（SEEDTIME_RELEASE_*），这样口令不会出现在进程参数与构建日志里。
val envSigningProps: Map<String, String?> = mapOf(
    "seedtime.release.storeFile" to System.getenv("SEEDTIME_RELEASE_STORE_FILE"),
    "seedtime.release.storePassword" to System.getenv("SEEDTIME_RELEASE_STORE_PASSWORD"),
    "seedtime.release.keyAlias" to System.getenv("SEEDTIME_RELEASE_KEY_ALIAS"),
    "seedtime.release.keyPassword" to System.getenv("SEEDTIME_RELEASE_KEY_PASSWORD")
)

val localSigningProp: (String) -> String? = { key ->
    (envSigningProps[key] ?: providers.gradleProperty(key).orNull ?: localProperties.getProperty(key))
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}

// ---- 版本号：单一事实源 ----
// 优先级：-Pseedtime.versionName → 环境变量 SEEDTIME_VERSION_NAME → 默认 1.0.0。
// CI 从 git tag（vX.Y.Z）传入，本地构建不传就用默认值，行为与旧版一致。
val resolvedVersionName = (
    providers.gradleProperty("seedtime.versionName").orNull
        ?: System.getenv("SEEDTIME_VERSION_NAME")
        ?: "1.0.0"
    ).removePrefix("v")

// 严格三段式，允许 -suffix 预发布（预发布仅用于本地验证，不建正式 Release）
val versionPattern = Regex("""^(\d+)\.(\d+)\.(\d+)(?:-[0-9A-Za-z.-]+)?$""")
val versionMatch = versionPattern.matchEntire(resolvedVersionName)
    ?: error("版本号必须是 X.Y.Z（可带 -suffix）：实际为 \"$resolvedVersionName\"")
val versionMajor = versionMatch.groupValues[1].toInt()
val versionMinor = versionMatch.groupValues[2].toInt()
val versionPatch = versionMatch.groupValues[3].toInt()

// versionCode 由 versionName 反算：major*10000 + minor*100 + patch。
// 这样 tag 一改，versionCode 必然单调递增，不会发出「装不上」的包。
val resolvedVersionCode = providers.gradleProperty("seedtime.versionCode").orNull?.toInt()
    ?: (versionMajor * 10000 + versionMinor * 100 + versionPatch)
require(resolvedVersionCode in 1..2_100_000_000) {
    "versionCode 越界（Android 上限 2100000000）：$resolvedVersionCode"
}

val releaseStoreFilePath = localSigningProp("seedtime.release.storeFile")
val releaseStorePassword = localSigningProp("seedtime.release.storePassword")
val releaseKeyAlias = localSigningProp("seedtime.release.keyAlias")
val releaseKeyPassword = localSigningProp("seedtime.release.keyPassword")
val releaseSigningReady =
    listOf(releaseStoreFilePath, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
        .all { !it.isNullOrBlank() }
// 相对路径按 app 模块目录解析，绝对路径原样使用
val releaseStoreFile = releaseStoreFilePath?.let { file(it) }

android {
    namespace = "com.binbin.seedtime"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.binbin.seedtime"
        minSdk = 24
        targetSdk = 36
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseSigningReady) {
            create("release") {
                storeFile = releaseStoreFile!!
                storePassword = releaseStorePassword!!
                keyAlias = releaseKeyAlias!!
                keyPassword = releaseKeyPassword!!
            }
        } else {
            logger.warn("local.properties 缺少 release 签名凭据，release 产物将保持未签名")
        }
    }

    buildTypes {
        release {
            if (releaseSigningReady) {
                signingConfig = signingConfigs.getByName("release")
            }
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests {
            isReturnDefaultValues = true
            isIncludeAndroidResources = true
        }
    }
}

androidComponents {
    beforeVariants { variant ->
        (variant as com.android.build.api.variant.HasUnitTestBuilder).enableUnitTest = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    // 显式声明：`SharedTransitionLayout` 在 androidx.compose.animation 里。
    // 之前只有 material3 的传递依赖，直接 import 属于隐式依赖，升 BOM 时可能静默失效。
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.junit)
    // JVM 单测里 org.json 只是 android.jar 的 stub，必须引真实实现才能测导出/导入
    testImplementation(libs.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
