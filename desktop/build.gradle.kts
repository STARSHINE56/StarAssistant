// 桌面（Windows / macOS / Linux）客户端：XingChen Assistant Desktop
//
// 定位：把安卓端「解析 + 下载」这一块搬到桌面，先做磁力元数据预览与直链多线程下载。
//
// 复用策略：磁力元数据（bencode / 种子解析 / 缓存站点）本身是纯 JVM 逻辑，直接引用 app 模块
// 的源文件，不再抄一份；android.util.Log 与 HttpClients 用本模块内的同包最小实现顶上
// （见 src/main/kotlin/com/yunx/desktop/shared/），app 侧一行都不用改。
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose") version "1.7.3"
}

kotlin {
    jvmToolchain(17)
}

// app 模块里可以直接复用的纯 JVM 源文件（逐个列出，避免把依赖 Android 的兄弟文件带进来）
val sharedSources = listOf(
    "../app/src/main/kotlin/com/yunx/app/data/download/MagnetLink.kt",
    "../app/src/main/kotlin/com/yunx/app/data/download/magnet/Bencode.kt",
    "../app/src/main/kotlin/com/yunx/app/data/download/magnet/TorrentMeta.kt",
    "../app/src/main/kotlin/com/yunx/app/data/download/magnet/MagnetMetaResolver.kt"
)

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    sharedSources.forEach { source(file(it)) }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
}

compose.desktop {
    application {
        mainClass = "com.yunx.desktop.MainKt"
        nativeDistributions {
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi)
            packageName = "XingChenAssistant"
            packageVersion = "1.2.1"
            // jpackage 在 Windows 上按 ASCII 读 --description，中文会直接让它抛 Input length = 1
            description = "XingChen Assistant Desktop - magnet metadata preview and multi-thread download"
            vendor = "STARSHINE56"
            windows {
                menuGroup = "星辰助手"
                shortcut = true
                // 固定升级 UUID，后续版本才能覆盖安装
                upgradeUuid = "8f1b3c2e-4a57-4d6e-9c1b-2f7a5d0e3b48"
            }
        }
    }
}
