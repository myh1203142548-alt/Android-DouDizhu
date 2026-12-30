# 单机斗地主 (DouDizhu)

[![Platform](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--35)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Offline](https://img.shields.io/badge/Offline-Local%20%26%20LAN%20Only-0F766E)](#离线隐私与权限说明)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

一款专为横屏牌桌打造的 Android 原生斗地主游戏（Kotlin + Jetpack Compose），支持**离线单机畅玩**、**单机残局保存与继续**、**同一局域网 / 手机热点 2–3 人实时直连对战**，并提供完整的**卸载重装留存与换机迁移**对战数据保存方案。

**[下载 Android 安装包（APK，约 10.5 MB）](https://github.com/myh1203142548-alt/Android-DouDizhu/releases/download/v1.1.0/DouDizhu-1.1.0.apk)**

支持 Android 7.0 及以上设备，无需登录 GitHub 即可下载。

---

## 界面预览

| 首页与场次入口 | 单机牌桌与出牌 | 局域网 / 热点联机大厅 |
| :---: | :---: | :---: |
| ![首页](docs/screenshots/home.png) | ![单机牌桌](docs/screenshots/game_table.png) | ![联机大厅](docs/screenshots/lan_lobby.png) |

| 联机房间等待席位 | 局域网多人实战牌桌 | 数据恢复预览 |
| :---: | :---: | :---: |
| ![联机等待](docs/screenshots/lan_waiting.png) | ![联机牌桌](docs/screenshots/lan_table.png) | ![恢复预览](docs/screenshots/restore_preview.png) |

---

## 核心特性

### 1. 完整斗地主规则与三档离线 AI
- **14 种标准牌型**：完整判定单张、对子、三不带、三带一、三带二、顺子、连对、飞机、飞机带单、飞机带双、四带二、四带两对、炸弹与王炸，严格遵守跟牌大小与压制规则。
- **完整叫分与结算流程**：支持叫分（1/2/3 分与不叫）、全部不叫自动重发、加倍 / 超级加倍、炸弹翻倍、春天 / 反春天倍率和欢乐豆低余额救济金。
- **三档离线场次与策略 AI**：
  - **新手场（简单 AI）**：轻松上手，保留基础随机性。
  - **经典场（普通 AI）**：支持 `HandDecomposer` 拆牌评估、农民配合让牌/喂牌、顶牌防守与炸弹纪律。
  - **大师场（困难 AI）**：额外结合已出牌信息执行记牌与残局控牌决策。

### 2. 单机残局保存与继续
- **自动与手动双存档**：单机对局每次叫分、出牌 / 过牌、加倍流程完成时自动记录残局，切入后台（`onStop`）也会保存当前牌局；离开牌桌时弹出「留在牌桌 / 放弃本局 / 保存并返回」三选对话框。
- **首页残局横幅**：存在未完成残局时首页展示「未完成残局」卡片，显示场次 · 阶段 · 角色（地主 / 农民）、三方剩牌数、当前倍数与保存时间，支持一键「继续残局」或「放弃」。
- **防误覆盖提醒**：带残局时开始按钮显示为「新开牌局」，点击会先弹出「覆盖当前残局?」提醒（可改选继续残局或覆盖并新开）；放弃残局同样需要二次确认。
- **完整还原牌局**：残局持久化到 `files/saved_match.json`（临时文件 + 重命名原子写入），恢复后完整还原三席手牌、底牌、叫分 / 加倍信息、当前回合、桌面上一手牌、炸弹与出牌历史、记牌器开关等，并自动接续 AI 回合；残局严格校验 54 张牌守恒与阶段合法性。
- **残局随备份迁移**：残局以 `savedMatch` 字段纳入备份快照与 SHA-256 校验，SAF `.json` 导出 / 导入、`DDZ1:` 迁移码与 Android 系统自动备份（`saved_match.json`）均可携带；恢复预览同时展示本机与存档中的残局信息，并兼容不含残局的 v1 旧备份。

### 3. 横屏牌桌交互与离线视听体验
- `sensorLandscape` 横屏沉浸布局，适配主流手机宽高比，清晰呈现底牌、手牌、出牌区与玩家状态气泡。
- 支持滑动连续选牌、出牌智能提示、选中牌型实时识别、可切换实时记牌器与报单/报双报警提醒。
- 内置基于 `AudioTrack` 程序化合成的离线 PCM 音效与可选触感震动反馈，无需额外音频资源依赖。

### 4. 同局域网 / 手机热点 2–3 人实时联机
- **零服务器直连**：多台手机连接同一 Wi-Fi 或任意一台开启手机热点即可开房对战，无需互联网、账号或中转服务器。
- **自动发现与手动直连双通道**：房主建房后通过 UDP 广播（端口 `45889`）被附近设备自动发现，同时支持手动输入房主 IP（TCP 端口 `45888`）直连。
- **AI 补位与断线接管**：支持 2 人开局自动由 AI 补齐第 3 席，若对局中有玩家掉线自动切换 AI 接管，保证牌局不中断。
- **视角映射与隐私防透视**：房主端通过 `SeatMapper` 将席位映射为每位玩家自己的本地视角，并仅下发脱敏投影后的快照，绝不暴露其他玩家手牌；客户端内置 `roundId`/`seq` 单调快照校验与 Ping/Pong 心跳保活，牌局结束自动零和结算。

### 5. 三层离线对战数据保存与换机迁移
确保玩家在**卸载重装**或**更换新手机**时保留完整对战数据（包含欢乐豆余额、总战绩与胜率、地主/农民分项统计、连胜记录、炸弹/春天统计、游戏偏好、最近 100 局对战记录与未完成残局，本地历史文件 `match_history.json` 及残局文件 `saved_match.json` 均采用原子写入）：
1. **Android 系统自动备份与直连换机**：配置 `backup_rules.xml` 与 `data_extraction_rules.xml`，并在战绩与设置变更时调用 `BackupManager.dataChanged()`，支持系统云备份与 `<device-transfer>` 换机迁移。
2. **文件导出 / 导入与可选自动同步（SAF）**：通过系统文件选择器导出或导入 `.json` 备份文件；绑定持久化授权目标文件后，可在每局结束自动同步更新备份。
3. **离线迁移码（`DDZ1:`）**：使用纯 Kotlin 实现的规范 JSON + SHA-256 完整性校验 + GZIP + URL-safe Base64 压缩编码为纯文本迁移码，可复制到备忘录或聊天记录，在新机粘贴即可恢复。
4. **恢复前预览校验**：无论是导入 `.json` 文件还是粘贴 `DDZ1:` 迁移码，都会先校验格式、版本与 SHA-256 摘要，并弹出数据预览框供玩家确认后再执行恢复。

---

## 离线隐私与权限说明

本应用无任何远程服务器、统计 SDK、广告或账号系统；单机人机对战在**飞行模式**下可完整运行。为支持局域网 / 手机热点多人直连与触感反馈，仅在 `AndroidManifest.xml` 中声明以下普通权限：

| 权限 | 用途说明 |
| :--- | :--- |
| `INTERNET` | 仅用于同一局域网 / 手机热点内的本地 TCP/UDP 点对点 Socket 通信（TCP `45888` / UDP `45889`），不连接任何远程服务器 |
| `ACCESS_NETWORK_STATE` | 检测当前 Wi-Fi / 热点网络连接状态 |
| `ACCESS_WIFI_STATE` | 读取局域网本机 IP 与广播地址用于房间发现 |
| `CHANGE_WIFI_MULTICAST_STATE` | 在局域网内发送和接收 UDP 房间发现广播包 |
| `VIBRATE` | 提供可选的出牌、炸弹与操作触感震动反馈 |

本应用**不申请**位置权限或任何运行时存储读写权限，备份导入导出均通过系统文件选择器（SAF）完成。

---

## 下载与安装

点击 [下载 DouDizhu-1.1.0.apk](https://github.com/myh1203142548-alt/Android-DouDizhu/releases/download/v1.1.0/DouDizhu-1.1.0.apk)，支持 Android 7.0 / API 24 及以上设备，直接安装即可，下载过程无需登录 GitHub。也可以前往 [v1.1.0 Release 发布页](https://github.com/myh1203142548-alt/Android-DouDizhu/releases/tag/v1.1.0) 下载。  
如需验证文件完整性，可比对 Release 附带的 [SHA256SUMS.txt](https://github.com/myh1203142548-alt/Android-DouDizhu/releases/download/v1.1.0/SHA256SUMS.txt)：

```bash
shasum -a 256 DouDizhu-1.1.0.apk
```

---

## 项目结构

```text
.
├── app/
│   ├── build.gradle.kts              # 模块构建与可选 Release 签名配置
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml   # 横屏声明、本地局域网权限、震动与系统备份规则
│       │   ├── java/com/doudizhu/app/
│       │   │   ├── MainActivity.kt
│       │   │   ├── audio/            # SoundEffects（程序化 PCM 音效）
│       │   │   ├── data/             # StatsRepository, BackupCodec（DDZ1: / JSON + SHA-256）, SavedMatchModels（残局快照与校验）
│       │   │   ├── engine/           # Card, HandType, HandEvaluator, HandDecomposer, MoveGenerator, DouDizhuAI
│       │   │   ├── game/             # GameState, GameViewModel
│       │   │   ├── lan/              # LanProtocol, LanMatchEngine, LanNetworkUtils,
│       │   │   │                     # LanDiscovery, LanHostServer, LanClientSession
│       │   │   └── ui/               # theme/, components/, screens/（Home, LanLobby, GameTable）
│       │   └── res/                  # 图标、主题、backup_rules.xml、data_extraction_rules.xml
│       └── test/java/com/doudizhu/app/
│           ├── data/BackupCodecTest.kt
│           ├── data/SavedMatchCodecTest.kt
│           ├── engine/
│           │   ├── DouDizhuAITest.kt
│           │   ├── GameLogicTest.kt
│           │   ├── HandEvaluatorTest.kt
│           │   └── MoveGeneratorTest.kt
│           └── lan/LanMultiplayerTest.kt
├── docs/screenshots/                 # 应用运行截图
├── gradle/wrapper/
├── keystore.properties.example       # 正式签名配置模板
├── CHANGELOG.md
├── LICENSE
├── build.gradle.kts
└── settings.gradle.kts
```

---

## 本地构建与测试

### 环境要求
- JDK 17
- Android SDK（`compileSdk 35`、`minSdk 24`、`targetSdk 35`）
- Gradle 8.11.1（仓库已内置 `gradlew` Wrapper）

### 常用命令

```bash
# 运行全部 JVM 单元测试与局域网集成测试（共 30 项）
./gradlew testDebugUnitTest

# 构建 Debug 安装包
./gradlew assembleDebug

# 构建 Release 安装包（未配置 keystore.properties 时自动使用默认签名）
./gradlew assembleRelease
```

### 使用自定义正式密钥签名

1. 将 `keystore.properties.example` 复制为 `keystore.properties`（已被 `.gitignore` 忽略）。
2. 填入你的密钥文件路径、别名与密码：
   ```properties
   storeFile=release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=YOUR_KEY_ALIAS
   keyPassword=YOUR_KEY_PASSWORD
   ```
3. 执行 `./gradlew assembleRelease`，输出产物位于 `app/build/outputs/apk/release/app-release.apk`。

---

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。
