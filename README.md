# DouyinLiquidDock

DouyinLiquidDock 是一个 LSPosed 模块，为抖音底部导航栏提供液态玻璃效果。配套应用可查看模块连接、抖音版本、AGSL 支持情况和最近一次底栏挂载记录。

## 使用条件

- 实时折射效果需要 Android 13 或更高版本。配套应用最低支持 Android 8.0。
- 设备需安装并启用 LSPosed。当前适配目标为抖音 41.3.0（`com.ss.android.ugc.aweme`），同时已开放抖音极速版（`com.ss.android.ugc.aweme.lite`）实验性作用域支持。

## 安装与检测

1. 安装 APK，在 LSPosed 中启用 Liquid Dock 并勾选抖音作用域。
2. 重新启动配套应用，进入「主页」检查 LSPosed 连接状态。
3. 完全退出并重新打开抖音。底栏成功挂载后，返回配套应用查看挂载时间、版本和标签数量。「重新检测」可手动刷新结果。
4. 在「设置 → 主题模式」选择跟随系统、浅色或深色。主题设置应用于配套应用的界面与玻璃效果。
5. 可在「设置 → 播放优化」开启「优先硬件解码（省电）」（默认关闭）。完全重启抖音后，模块会优先使用硬解，并按设备硬解能力减少 ByteVC2 / AV1 软解请求，不改写或锁定抖音配置文件。

## 本地构建

安装 JDK 17 或更高版本及 Android SDK Platform 37.2，在 `local.properties` 中配置 `sdk.dir`，也可使用 `ANDROID_HOME` 指定 SDK。使用项目自带的 Gradle Wrapper 构建调试包。

```powershell
.\gradlew.bat :app:assembleDebug
```

在 macOS 或 Linux 下运行 `./gradlew :app:assembleDebug`。成功构建后的 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 致谢

- 液态玻璃底栏的设计灵感来自 [allenyelger-hash/LiquidDock](https://github.com/allenyelger-hash/LiquidDock)。
- 配套应用的折射、交互高光与阻尼拖动组件改编自 [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)，使用 Apache License 2.0。
- HyperOS 风格的界面与偏好设置组件来自 [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix)。
