pluginManagement {
    // 国内本地走阿里云镜像；境外 CI 直连官方源（CI 里设 SEEDTIME_NO_MIRROR=1）。
    // 原因：镜像对境外 IP 的响应会让 Gradle 的插件解析直接判失败
    // （KSP 插件 marker 在官方源明明存在，却报 "not found in any of the following sources"）。
    val useMirror = System.getenv("SEEDTIME_NO_MIRROR") != "1"
    repositories {
        if (useMirror) {
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/gradle-plugin")
            maven("https://maven.aliyun.com/repository/public")
        }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (System.getenv("SEEDTIME_NO_MIRROR") != "1") {
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/public")
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "SeedTime"
include(":app")
