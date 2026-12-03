# 少女庭园自动化 —— 原生 App 重构方案（交接文档）

> 本文档用于把「用原生 App 替代 AutoJs6 脚本」这一新方案的完整上下文交接给新对话。
> 写于 2026-12-03，游戏版本：迷宫探索（Muv-Luv Girls Garden，ERO LABS 国际版，包名 `com.erolabs.kms.muvluvgg`）。

---

## 一、用户真实诉求（最重要，别搞错）

1. **要原生 Kotlin App**，不要 AutoJs6 脚本。最终产物是**一个 APK**，装完即用。
2. **不要依赖第三方**：不用 Termux、不用云端 API、不用任何外部服务。
3. **核心痛点是分辨率适配**——现有脚本靠像素级模板匹配，换手机/换分辨率就废。用户希望「别人用别的手机也能用」。
4. **只有战斗中的 SKIP 需要毫秒级响应**，其他所有操作（选卡、选遗物、强化、结算、路线选择）慢几秒完全可以接受。
5. 用户明确质疑：「VLM 不也依旧是看图点击？」——这个疑问是对的，VLM 的价值不在「更聪明」，而在**分辨率无关**。

---

## 二、已确认的技术事实（有实测依据）

### 2.1 现有脚本的技术债（为什么必须换架构）

| 问题 | 实测证据 |
|---|---|
| 模板匹配是像素级，分辨率绑定 | 模板按 2400×1080 裁剪，`scale = 当前宽/2400` 缩放后仍会在非等比缩放下失配 |
| 阈值极其脆弱 | P3 卡片真卡匹配度 **0.9161**，阈值 0.93 时全部失效；降到 0.90 才勉强能用 |
| 游戏版本更新后模板全废 | 真卡匹配度从 0.99 掉到 0.91 以下 |
| `ocr.detect()` 会回收传入图像 | 第二次调用必崩 `IllegalStateException: 图像资源已被回收` |
| MediaProjection 与系统录屏互斥 | Android 全系统只允许一个 MediaProjection 会话 |

### 2.2 SKIP 按钮（已实测）

- 模板：`btn_skip.jpg`，**174×53**
- 从真实战斗画面裁剪，蓝色洞穴场景匹配 **0.9972**，绿色森林 **0.9628**
- 位置：**右上角**（用户口述纠正，此前误记为右下角）
- **Boss 战没有 SKIP**，只有 ⏸ 暂停按钮

### 2.3 截图与录屏

- 游戏始终横屏 **2400×1080**
- `adb shell screenrecord` 走 **SurfaceFlinger**，不占 MediaProjection，**可与脚本同时运行**（已实测：录制 15 秒输出 4.48 MB / 2.51 Mbps 有效 MP4）
- 系统录屏 App 走 MediaProjection，**与脚本互斥**

### 2.4 卡片优先级表（用户提供，权威）

```
P1: 龙宫矿核心、龙宫收藏
P2: 双重连击、共鸣、超载突袭、绝对领域、快速代码、增幅齿轮、相位转移、精英增幅
P3: 活力核心、复苏、能量电池、新星恢复、系统修复
P4: 三位一体AP、装甲齿轮、丰收、下压力、生命爆发、生命之力、镜面反射、哈尔护盾、
    脉冲、爆裂、烈焰地狱、伤害减免
```
同级多张随机选。

---

## 三、目标架构

### 3.1 双层解耦（核心设计）

```
Kotlin App 进程
│
├─ CaptureService（唯一的截图层）
│    MediaProjection → ImageReader → AtomicReference<Bitmap> 最新帧
│                                    ↑            ↑
├─ SkipWatcher 线程 ─────────────────┘            │   每 200~300ms
│    读最新帧 → ROI 内找 btn_skip → 命中即点       │
│                                                  │
└─ BrainLoop 线程 ─────────────────────────────────┘   每 2~5s
     读最新帧 → VLM 推理 → JSON 语义动作 → 执行
```

**三个关键约束**：

1. **截图只能有一个来源**。MediaProjection 全系统只能开一个会话，必须由 `CaptureService` 统一持有，两个线程通过 `AtomicReference<Bitmap>` 读最新帧。**绝不能让 SKIP 线程自己开截图**，会直接冲突。
2. **SKIP 用 ROI 加速**。全图 2400×1080 跑 `matchTemplate` 约 30~50ms；限定右上角 ROI（约 600×300）可压到 5ms 以内。
3. **两线程优先级相反**。`SkipWatcher` 高优先级（不能漏 SKIP），`BrainLoop` 低优先级（慢无所谓但不能吃满 CPU）。

### 3.2 模块划分

| 模块 | 职责 | 技术 |
|---|---|---|
| `CaptureService` | 持有 MediaProjection，输出最新帧 | `MediaProjection` + `ImageReader` |
| `SkipWatcher` | 高频找 SKIP 并点击 | OpenCV `matchTemplate`（限 ROI） |
| `BrainLoop` | 截图 → VLM → 语义动作 | llama.cpp JNI + Qwen2-VL-2B |
| `ActionExecutor` | 语义动作 → 坐标 → 点击 | `AccessibilityService` |
| `ScreenRouter` | 状态机，防重复动作 | 纯 Kotlin |
| `FloatyView` | 悬浮球（开始/暂停/状态） | `WindowManager` |

### 3.3 VLM 输出协议（关键设计）

**不要让 VLM 直接输出像素坐标**。VLM 精确定位能力差，给的坐标可能差几十像素，出错后无法判断是模型算错还是界面变了。

**让它输出语义动作**：

```json
{
  "screen": "relic_select",
  "action": "tap_card",
  "target": "second",
  "reason": "第二张是能量电池(P3)，另两张不在优先级表内"
}
```

程序侧维护「语义 → 坐标」映射：

| 语义 | 坐标来源 |
|---|---|
| `tap_card: first/second/third` | 三宫格固定比例位置（x≈24.8%/47.4%/69.8%, y≈50.8%） |
| `tap: skip` | 交给 SkipWatcher |
| `tap: next` | 模板 `real_next.jpg` |
| `tap: done` | 模板匹配 |
| `tap: route_left` | 模板 `real_arrow_left.jpg` |

**坐标一律用屏幕百分比存储，不用绝对像素**——这是分辨率无关的关键。

### 3.4 VLM Prompt 骨架

```
你是《迷宫探索》游戏的自动操作助手。看截图，判断当前界面并决定下一步动作。

界面类型：main / route_select / battle / result / card_select / relic_select / enhance / event

卡片优先级（同优先级内随机选）：
P1: 龙宫矿核心、龙宫收藏
P2: 双重连击、共鸣、超载突袭、绝对领域、快速代码、增幅齿轮、相位转移、精英增幅
P3: 活力核心、复苏、能量电池、新星恢复、系统修复
P4: 三位一体AP、装甲齿轮、丰收、下压力、生命爆发、生命之力、镜面反射、哈尔护盾、
    脉冲、爆裂、烈焰地狱、伤害减免

只输出 JSON，不要任何解释文字：
{"screen":"...","action":"...","target":"...","reason":"..."}
```

---

## 四、必须先验证的三件事（决定方案成败）

### 4.1 无障碍节点树有没有内容（优先级最高，可能直接省掉 VLM）

Unity 游戏用 Canvas 渲染，按钮可能**没有任何无障碍节点**。

**验证方法**：游戏在选卡/强化界面时执行
```bash
adb shell uiautomator dump /sdcard/ui.xml
adb shell cat /sdcard/ui.xml
```

**结果决定架构**：

| 结果 | 架构 | 特点 |
|---|---|---|
| **有节点**（能找到 "SKIP"、"下一步"、"探索准备" 等文字） | 无障碍节点 + 相对坐标 | **极快(<1ms)、无模型、分辨率无关、100% 准确** |
| **空节点** | 才需要 VLM | 慢(3~8s)、占 2GB、但分辨率无关 |

**这一步没做之前，不要开始写 VLM 部分。**

### 4.2 端侧 VLM 真实速度

需要测三个数：
1. 模型加载耗时
2. 单次推理延迟（关键，超过 15 秒就没意义）
3. 中文卡片名识别准确率（"能量电池" vs "核心力量"）

**模型候选**：

| 模型 | 量化体积 | 中文 UI | 手机可行 |
|---|---|---|---|
| **Qwen2-VL-2B-Instruct (GGUF Q4_K_M)** | ~1.2 GB | 强 | ⭐ 首选 |
| MiniCPM-V 2.0 | ~1.7 GB | 强（OCR 最好） | 可以 |
| Moondream2 1.8B | ~1.1 GB | 弱 | 一般 |
| SmolVLM-256M | ~300 MB | 弱 | 快但认不准字 |

**注意**：Qwen2-VL 除主模型外**还需要 `mmproj` 视觉投影层文件**（约 600 MB），缺了无法处理图像。

**参考延迟**（需实测验证）：PC 上 4050 笔记本约 0.3s/次，手机 CPU 预计慢 10~20 倍，即 **3~8 秒**。

### 4.3 对话框坐标换算

三宫格卡片的中心位置需要用**屏幕百分比**标定，然后在不同分辨率下换算。需要至少两种分辨率验证（如 2400×1080 和 2160×1080）。

---

## 五、开发环境现状

| 项目 | 状态 | 说明 |
|---|---|---|
| Android SDK | ✅ `D:\android-sdk` | build-tools 34.0.0、platform android-34 |
| JDK | ✅ 17.0.20 | 可用 |
| **NDK** | ❌ **未安装** | 编 llama.cpp `.so` 必需，需下载约 3GB |
| Gradle | ⚠️ 无系统安装 | 可用 wrapper |
| Android Studio | ❌ 未安装 | 纯命令行构建需要自己配 wrapper |
| 手机连接 | 需重新确认 | 曾用 `D:\android-sdk\platform-tools\adb.exe`，设备序列号 `10AE9B31BZ001MR` |

**adb 路径**：`D:\android-sdk\platform-tools\adb.exe`

---

## 六、现有可复用资产

### 6.1 模板图（在 `D:\AI\project\MazeExplorer\assets\`）

**所有模板都必须从真实游戏截图裁剪**，用户提供的设计图往往对不上（曾因使用非实拍图导致 SKIP 匹配只有 0.883 而完全失效）。

```
buttons/
  btn_skip.jpg            174×53    SKIP 按钮（已验证 0.9972）
  real_next.jpg           325×80    战斗结算「下一步」
  real_next2.jpg          288×80    SEARCH RESULTS 界面「下一步」
  real_next3.jpg          306×73    事件页「下一步」
  real_zhunbei.jpg        253×62    「探索准备」
  real_tansuo.jpg         385×80    「探索」
  real_arrow_left.jpg     48×56     区域号左边的小箭头（循环刷怪用）
  btn_leave.jpg           280×64    「离开」
ui/
  relic_title.jpg         540×88    「遗物选择」标题
cards/
  RELIC_01_maichong.jpg   491×260
  RELIC_02_baolie.jpg
  RELIC_03_lieyan.jpg
  RELIC_04_shanghaijianmian.jpg  514×260
  P1_01_longgong.jpg / P1_23_longgongshoucang.jpg
  P2_02_shuangchong.jpg ... P2_09_jingying.jpg（8 张）
  P3_10_huoli.jpg ... P3_14_xitong.jpg（5 张）
  P4_15_sanwei.jpg ... P4_22_haer.jpg（8 张）
```

### 6.2 现有 JS 脚本（逻辑可移植）

```
D:\AI\project\MazeExplorer\
  main.js                  界面与入口
  core/vision.js           图像识别封装（模板匹配/缩放/缓存）
  core/config.js           配置与强化项目目录
  core/floaty.js           悬浮球
  core/logger.js           日志
  modules/mazeExplore.js   主循环：界面识别、选卡、选关、点击
  modules/maze/enhance.js  强化流程（OCR 识别分类与项目）
```

**界面识别分支顺序**（已验证可用，可直接移植成状态机）：

```
① 强化界面
② 路线选择界面
③ 事件页面
④ 主界面（探索准备）
⑤ 编队界面（探索）
⑥ 战斗中（SKIP）
⑦ 结算（下一步，三种不同的下一步按钮）
⑧ 奖励卡片选择
⑨ 离开
⑩ 超时暂停（推关 120s / 循环 60s 无匹配则暂停）
```

### 6.3 强化流程（已验证全部跑通）

每轮结束进强化界面，按配置的三个目标依次强化：

1. 切分类 tab → 切子分类 tab → 购买倍率升到 MAX → 点「最大强化」
2. 目标是「采掘」「类型装备（物理型/EN型/敏捷型）」「圣遗物（HP/攻击力/防御力/行动速度/暴击率）」
3. 目标缺失自动跳过
4. 全部完成后点「完成」
5. 有剩余矿石弹窗 → 点 OK

**实测日志**（成功案例）：
```
[04:50:15] 切换分类 -> 采掘
[04:50:19] 购买倍率已是 MAX
[04:50:21] 强化 采掘 > 采掘效率（资金）
[04:50:24] 切换分类 -> 类型装备
[04:50:27] 切换子分类 -> 物理型
[04:50:31] 强化 类型装备>物理型 > 装备传感器
[04:50:34] 切换分类 -> 圣遗物
[04:50:43] 点击「完成」
[04:50:45] --- 强化结束 ---
```

---

## 七、建议的推进顺序

### 第一步：验证无障碍节点树（不做别的）

游戏进不去也没关系，等能进的时候 dump 一次即可。**这一步的结论决定整个架构**。

### 第二步：搭 Kotlin 工程骨架（不依赖 VLM）

实现 `CaptureService` + `SkipWatcher` + `ActionExecutor` + `FloatyView`。
这层**完全不碰 VLM**，可以立刻验证「截图 → 找 SKIP → 点击」这条链路。
即使后面 VLM 失败，这部分成果也能独立使用。

### 第三步：装 NDK，编译 llama.cpp

验证能否产出 arm64-v8a 的 `.so`。

### 第四步：接 VLM，测真实延迟

用真实游戏截图喂 Qwen2-VL-2B，记录加载时间、单次延迟、卡片名识别准确率。

### 第五步：整合打包

模型放 assets（约 2GB，首次启动解压到内部存储），或首次运行时下载。

---

## 八、已知的坑（务必避开）

1. **不要用第三方分辨率截图裁模板**——必须实拍。
2. **不要把 VLM 输出当坐标用**——只接受语义动作。
3. **不要让两个模块各自开 MediaProjection**——会被系统拒绝。
4. **Boss 战没有 SKIP 按钮**，别当成识别失败。
5. **`ocr.detect()` 类的东西会带走传入的图像对象**——任何 OCR/VLM 调用后不要再访问原图。
6. **游戏版本更新后所有模板都会漂移**——这是换架构的根本原因，新方案要能自愈。
7. **Android 14+ 的 MediaProjection 需要 `FOREGROUND_SERVICE_MEDIA_PROJECTION` 权限和前台服务**。

---

## 九、参考：现有成品（供对照，不要照抄架构）

- 仓库：https://github.com/Gozuin/shonv-tingyuan-auto-maze （公开）
- 内含：APK（v1.0.0 早期构建）+ 完整源码 + README
- 录屏工具：`tools/record.ps1`（用 `adb shell screenrecord` 绕开 MediaProjection 冲突）
- **注意**：仓库里的 APK 不含后续修复，源码是新的但需自行打包

---

## 十、一句话总结

**先把「无障碍节点树有没有内容」验证掉**——有节点的话，整个方案可以做得极轻极快、完全不用 VLM；没节点才轮到 VLM 上场。在此之前不要投入写 VLM 相关代码。
