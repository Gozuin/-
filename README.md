# 少女庭园迷宫冒险

原生 Android 自动化工具，用于《少女庭园》迷宫探索循环。项目已由 AutoJs6 脚本重构为 Kotlin 原生 App。

## 功能

- 单 APK 运行，不依赖 AutoJs6。
- MediaProjection 整屏截图。
- AccessibilityService 执行点击。
- 战斗 SKIP 独立高频检测。
- 探索准备、编队、结算、路线、事件、Boss 离开和强化流程循环。
- 迷宫探索不再执行每轮左箭头退回上一关。
- 主线自动推进：剧情、战斗、选项、奖励和 CG 流程。
- 中间可选列路线节点识别。
- 30 类遗物图标 TFLite 特征模型与图标兜底匹配。
- 遗物优先级 P1-P4，识别失败时回退图标特征和 OCR。
- 强化目标配置和循环模式设置。
- 分辨率检测：显示当前分辨率和脚本需要的 2400×1080，并可跳转显示设置。

## 构建环境

- JDK 17
- Android SDK 34
- Gradle 8.9

```powershell
.\gradlew.bat :app:assembleDebug
```

APK 输出：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 首次使用

1. 安装 APK。
2. 打开 App，进入「无障碍设置」，开启「少女庭园迷宫冒险点击服务」。
3. 回到 App 配置运行模式和三个强化目标，点击「保存设置」。
4. 点击「开始循环」。
5. 屏幕录制授权选择「整个屏幕 / 整屏录制」。

## 模型

- `card_icon_embedder.tflite`
- `card_embeddings.json`

模型用于识别 27 张优先卡中央图标。当前覆盖 P1-P4 优先卡池，不包含游戏全部卡牌。

## 注意

- 需要开启无障碍、屏幕截图和通知权限。
- 建议关闭电池优化，避免后台服务被系统终止。
- 不同设备和游戏版本可能仍需补充截图或图标样本。

