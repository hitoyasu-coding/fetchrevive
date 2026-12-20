import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 所有本地凭证（签名、Key、推送）只从 local.properties 读取，该文件不提交到版本库。
val localProperties = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun localProp(key: String): String = localProperties.getProperty(key, "").toString()
val hasReleaseSigning = localProp("RELEASE_STORE_FILE").isNotBlank()

android {
    namespace = "com.example.fetchrevive"
    compileSdk = 37

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = rootProject.file(localProp("RELEASE_STORE_FILE"))
                storePassword = localProp("RELEASE_STORE_PASSWORD")
                keyAlias = localProp("RELEASE_KEY_ALIAS")
                keyPassword = localProp("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // 配置了发布签名则沿用，未配置时用系统默认 debug 签名，保证克隆后即可运行。
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                // 未配置发布签名时用系统默认 debug 签名，确保产物可直接安装。
                signingConfig = signingConfigs.getByName("debug")
            }
            isMinifyEnabled = false
        }
    }

    defaultConfig {
        applicationId = "com.example.fetchrevive"
        minSdk = 31
        targetSdk = 37
        versionCode = 19
        versionName = "2.3"
        // 虚拟定位开关：给 UI 展示版用，固定坐标到广州大学城，避免暴露真实位置。
        // 通过 local.properties 的 VIRTUAL_LOCATION=true 开启；默认关闭（真实定位）。
        buildConfigField("Boolean", "VIRTUAL_LOCATION", localProp("VIRTUAL_LOCATION").equals("true", ignoreCase = true).toString())

        manifestPlaceholders["UMENG_APPKEY"] = localProp("UMENG_APPKEY").ifBlank { project.findProperty("UMENG_APPKEY")?.toString().orEmpty() }
        manifestPlaceholders["UMENG_MESSAGE_SECRET"] = localProp("UMENG_MESSAGE_SECRET").ifBlank { project.findProperty("UMENG_MESSAGE_SECRET")?.toString().orEmpty() }
        manifestPlaceholders["UMENG_CHANNEL"] = localProp("UMENG_CHANNEL").ifBlank { project.findProperty("UMENG_CHANNEL")?.toString().orEmpty() }
        manifestPlaceholders["XIAOMI_APP_ID"] = localProp("XIAOMI_APP_ID").ifBlank { project.findProperty("XIAOMI_APP_ID")?.toString().orEmpty() }
        manifestPlaceholders["XIAOMI_APP_KEY"] = localProp("XIAOMI_APP_KEY").ifBlank { project.findProperty("XIAOMI_APP_KEY")?.toString().orEmpty() }
        manifestPlaceholders["OPPO_APP_KEY"] = localProp("OPPO_APP_KEY").ifBlank { project.findProperty("OPPO_APP_KEY")?.toString().orEmpty() }
        manifestPlaceholders["OPPO_APP_SECRET"] = localProp("OPPO_APP_SECRET").ifBlank { project.findProperty("OPPO_APP_SECRET")?.toString().orEmpty() }
        buildConfigField("String", "UMENG_APPKEY", "\"${localProp("UMENG_APPKEY").ifBlank { project.findProperty("UMENG_APPKEY")?.toString().orEmpty() }}\"")
        buildConfigField("String", "UMENG_MESSAGE_SECRET", "\"${localProp("UMENG_MESSAGE_SECRET").ifBlank { project.findProperty("UMENG_MESSAGE_SECRET")?.toString().orEmpty() }}\"")
        buildConfigField("String", "UMENG_CHANNEL", "\"${localProp("UMENG_CHANNEL").ifBlank { project.findProperty("UMENG_CHANNEL")?.toString().orEmpty() }}\"")
        buildConfigField("String", "XIAOMI_APP_ID", "\"${localProp("XIAOMI_APP_ID").ifBlank { project.findProperty("XIAOMI_APP_ID")?.toString().orEmpty() }}\"")
        buildConfigField("String", "XIAOMI_APP_KEY", "\"${localProp("XIAOMI_APP_KEY").ifBlank { project.findProperty("XIAOMI_APP_KEY")?.toString().orEmpty() }}\"")
        buildConfigField("String", "OPPO_APP_KEY", "\"${localProp("OPPO_APP_KEY").ifBlank { project.findProperty("OPPO_APP_KEY")?.toString().orEmpty() }}\"")
        buildConfigField("String", "OPPO_APP_SECRET", "\"${localProp("OPPO_APP_SECRET").ifBlank { project.findProperty("OPPO_APP_SECRET")?.toString().orEmpty() }}\"")
        buildConfigField("String", "PUSH_BACKEND_URL", "\"${localProp("PUSH_BACKEND_URL").ifBlank { project.findProperty("PUSH_BACKEND_URL")?.toString().orEmpty() }}\"")
        // 高地图 Key 默认注入；为空时需在应用“设置”页填写，或配置 local.properties 的 AMAP_KEY。
        buildConfigField("String", "AMAP_KEY", "\"${localProp("AMAP_KEY")}\"")

        ndk {
            // 仅保留 64 位架构，显著减小包含高德 native 库的安装包。
            abiFilters += listOf("arm64-v8a")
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
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom-alpha:2026.08.01"))
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    // ColorOS 17 风格组件库（社区开源复刻，非 OPPO 官方 SDK）
    implementation("io.github.itoseo:coui:0.0.1-alpha11")

    // 开源液态玻璃组件：Mochi Compose（Apache-2.0）
    implementation("io.github.kyant0:backdrop:1.0.6")
    implementation("io.github.kyant0:shapes:1.2.0")
    implementation("io.github.kyant0:capsule:2.1.3")
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation("io.github.feice11:mochi-compose:0.3.0")
    implementation("io.github.feice11:mochi-icons:0.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.4.0")

    // 大屏窗口尺寸类别
    implementation("androidx.compose.material3:material3-window-size-class:1.4.0")

    // 高德地图与定位 SDK（合包，含 3D 地图 + 定位 + 搜索）
    implementation("com.amap.api:3dmap-location-search:11.3.100_loc11.3.000_sea9.8.1")

    // 友盟 U-Push + 小米 / OPPO 厂商通道
    implementation("com.umeng.umsdk:common:10.0.2")
    implementation("com.umeng.umsdk:asms:1.8.7.2")
    implementation("com.umeng.umsdk:push:7.0.4")
    implementation("com.umeng.umsdk:xiaomi-umengaccs:2.3.0")
    implementation("com.umeng.umsdk:xiaomi-push:7.12.4")
    implementation("com.umeng.umsdk:oppo-umengaccs:2.4.0")
    implementation("com.umeng.umsdk:oppo-push:4.3.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
