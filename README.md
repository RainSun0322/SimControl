# SimControl — 双卡网络、VoWiFi 与号码归属地管理模块

**SimControl**（包名：`io.github.wificalling.simcontrol`）是一个运行在 **Android 11 + LSPosed + Magisk Root** 环境下的双卡网络控制与高通基带/IMS 编排模块。它提供按卡槽独立控制蜂窝射频（Radio Power）与 Wi-Fi 通话（VoWiFi）、VoWiFi 受控激活与基带国家码/IMS 短信能力同步、移动数据与断网保护及自动恢复、**方案 A 网络国家码持久修正与历史通话记录归属地修复**，以及实时状态核验与诊断导出。

> **多机型分支导航**：`main` 分支面向 **Redmi K20 Pro / Mi 9T Pro（`raphael` / Android 11）**；**小米 11（`venus` / HyperOS 2 / Android 14）** 的社区适配版本位于独立的 [`venus` 分支](https://github.com/RainSun0322/SimControl/tree/venus)（独立包名 `io.github.wificalling.simcontrol.venus`，当前为实验性适配，原生地区工具仅放行 `OS2.0.3.0.UKBMIXM` 固件并主要基于单卡验证），详见 [小米 11 安装与使用说明](https://github.com/RainSun0322/SimControl/blob/venus/venus/README.md) 与 [真机验证记录](https://github.com/RainSun0322/SimControl/blob/venus/venus/VERIFICATION.md)。

---

## 1. 适用环境与运行前置条件

| 项目 | 要求与说明 |
| :--- | :--- |
| **应用包名** | `io.github.wificalling.simcontrol` |
| **当前版本** | `1.0-test15`（`versionCode=114`，Phone Hook 构建号 `2026-11-13-sim13`） |
| **系统版本** | Android 11（API 30，`minSdkVersion=29`，`targetSdkVersion=30`） |
| **目标机型与固件** | 针对 Redmi K20 Pro / Xiaomi Mi 9T Pro（`raphael_eea`）及配套高通基带固件适配；模块内置 `assets/country-reader/firmware.sha256` 对 `/vendor/firmware_mnt/image` 下的 17 个 modem 镜像分片进行 SHA-256 校验，确保原生 DIAG/QMI 内存偏移读写安全 |
| **LSPosed 作用域** | 必须启用模块并勾选以下 3 个作用域：<br>1. `com.android.phone`（电话服务 / PhoneRuntime）<br>2. `com.android.systemui`（系统界面 / 状态栏与快捷磁贴）<br>3. `org.codeaurora.ims`（高通 IMS 服务 / ImsCountryHook） |
| **Root 权限** | 需要授予 `io.github.wificalling.simcontrol` Root 权限（Magisk / KernelSU），用于执行基带 DIAG/EFS 工具（`ram0`、`ram1`、`efs`、`sms-flags`）、读取 IMS HAL 状态以及通过 `app_process` 扫描/修复系统通话记录数据库 |

---

## 2. 核心功能概览

### 2.1 首页：双卡独立蜂窝与 VoWiFi 控制 + 地区设置与历史修复
- **按卡独立射频与 VoWiFi 开关**：
  - 支持对 **SIM 1 / SIM 2** 分别独立开关 **蜂窝搜索（Cellular Radio）** 与 **Wi-Fi 通话（VoWiFi）**。典型场景如：SIM 1 保持正常待机与移动数据（例如，需要偶尔使用漫游流量，或是不支持VoWiFi，或是漫游状态下接收短信免费），SIM 2**关闭蜂窝搜索**仅通过 Wi-Fi 通话待机，避免境外漫游搜网耗电或产生漫游费。
  - 在 `com.android.phone` 进程内通过 Hook `ServiceStateTracker`（构造函数、`setRadioPower`、`setPowerStateToDesired`）及 `Settings.Global`（`simcontrol_enabled`、`simcontrol_radio_mask`）持久维持射频状态，跨重启与飞行模式切换自动生效。
- **移动数据与 Wi-Fi 自动协同切换**：
  - 模块激活状态下，开启任一 SIM 卡的移动数据时会先自动关闭 Wi-Fi；当连接上 Wi-Fi 网络后，会自动关闭双卡的用户移动数据开关，防止意外走蜂窝流量。
- **状态栏图标与飞行模式磁贴定制**：
  - Hook `com.android.systemui`（`StatusIcons`、`IconPolicy`），按卡槽实际策略独立展示原生信号/漫游图标、仅飞行图标与 VoWiFi 图标。
  - 接管快捷设置面板中的 **飞行模式磁贴**（`MiuiAirplaneModeTile` / `AirplaneModeTile`）：单击切换标准飞行覆盖模式，长按直接打开 SimControl 主界面。
- **每卡底部行：地区设置（左侧 3/4）+ 重设历史（右侧 1/4）**：
  - **地区设置（方案 A：网络国家码持久修正）**：
    - **问题根因**：当某张 SIM 卡（如英国卡 `GB`）关闭蜂窝射频仅使用 VoWiFi 时，`ServiceStateTracker.getLocaleTracker()` 的网络国家码为空，Android 11 的 `PhoneInterfaceManager.getNetworkCountryIsoForPhone(int)` 会回退读取 `EmergencyNumberTracker` 的国家码。由于双卡共用无线电环境，紧急号码跟踪器常被另一张在线国内卡（`cn`）污染，导致 `country_detector`（`ComprehensiveCountryDetector`）、通话记录（`CallLog`）及 Google 电话（`com.google.android.dialer`）将英国本地号码（如 `07...`）按中国 `+86` 解析，错误显示为“广东梅州 / 广西百色 / 广东惠州”等国内归属地。
    - **持久修正机制**：在 `com.android.phone` 中 Hook `PhoneInterfaceManager#getNetworkCountryIsoForPhone(int)`。支持每卡独立选择三种模式：
      1. **关蜂窝时自动修正（推荐）**：当该卡蜂窝关闭或系统返回空/异常回退值（如被邻卡污染为 `cn`）时，自动返回目标国家码（优先读取配置的 2 位 ISO 码，留空则回退至 VoWiFi 国家码配置或 SIM 卡自身的 `SimCountryIso` / `gsm.sim.operator.iso-country`）。
      2. **始终强制指定国家码**：无论蜂窝是否开启，始终向系统返回该卡的目标 ISO 国家码。
      3. **关闭此卡修正**：完全透传系统原始返回值。
    - **开机自启与即时刷新**：配置保存在 Device Protected Storage（`/data/user_de/0/io.github.wificalling.simcontrol/shared_prefs/config.xml`）并同步镜像至 `Settings.Global`（`simcontrol_net_fix`、`simcontrol_net_mode_0/1`、`simcontrol_net_iso_0/1`），开机解锁前即可在 `com.android.phone` 生效；修改配置或主用卡国家码变化时，自动触发 `country_detector` 立即重新检测系统国家码。
  - **重设历史（旧通话记录与拨号盘缓存修复）**：
    - 通过 Root `su -mm -c`（切换至全局主挂载命名空间，并兼容 `/data_mirror/data_ce|de/null/0/...` 路径，规避 Android 11 AppData 隔离限制）启动 `app_process` 执行 `HistoryRepairCli`。
    - **只读扫描预览**：修改前先扫描并展示可修复的通话记录条数、待清理的无效缓存条数、Google 电话缓存状态及逐条修改前后对比示例。
    - **自动备份与安全写回**：执行修复前自动将原数据库完整备份至 `/data/user_de/0/io.github.wificalling.simcontrol/files/history-backup-<timestamp>/`；按目标国家码（如 `GB`）利用 `PhoneNumberUtils` 重新计算 `countryiso`、`formatted_number`、`normalized_number`（修正为 `+44...`）、`matched_number`，清空错误的中文 `geocoded_location`，并清理 Google 电话的 `annotated_call_log.db` 与 `phone_lookup_history.db` 脏缓存，随后重启拨号盘进程触发重算。

### 2.2 VoWiFi 页：受控激活编排、国家码、IMS 能力与保护恢复
- **VoWiFi 国家码策略（每卡独立）**：
  - 支持 **指定国家码**（输入 2 位 ISO 码并支持自动补全）、**跟随 SIM 国家码** 或 **保持当前状态**。
  - 结合 `org.codeaurora.ims` 进程内的 `ImsCountryHook` 与原生高通 DIAG/EFS 工具（`ram0`、`ram1`、`efs`），在进程级与基带内存级同步国家码。
- **IMS 能力与短信配置（每卡独立）**：
  - 支持保持当前状态，或自定义 **本地网络（Home）/ 漫游网络（Roaming）** 的 VoLTE、VoWiFi、VT（视频通话）、UT（补充业务）能力掩码，以及 **IMS 短信总开关（SMS over IP）**（通过原生工具 `sms-flags` 读写基带状态）。
- **受控开启流程（`Coordinator` / `CoordinatorService`）**：
  - 在 `PhoneRuntime` 中设有 WFC 前置门控（Pre-Gate），未获得 `Coordinator` 确认前阻止过早向运营商发起未准备好国家码的 WFC 注册。
  - 点击底部 **开启 Wi-Fi 通话** 后，自动按序执行：启动目标卡 VoWiFi 开关 ➔ 写入并核验国家码与 IMS 短信标志 ➔ 执行受保护的单次 Wi-Fi 重连（25 秒断网保护豁免期，见 `WifiReconnectPolicy`）➔ 等待 VoWiFi 注册成功 ➔ 连续 3 次稳定回读核验通过后完成激活。
- **数据与断网保护及自动恢复（`Policy` / `RecoveryState` / `PublicIp`）**：
  - **保护级别**：
    - `关闭 (0)`：不自动中断 VoWiFi。
    - `标准 (1)`：当触发卡开启移动数据时，自动暂停受保护卡的 VoWiFi，防止通过错误的IP尝试注册VoWiFi。
    - `严格 (2)`：在标准保护基础上，当 Wi-Fi 断开连接时也立即关闭 VoWiFi。
  - **自动恢复方式**（仅针对因保护规则被暂停的卡）：
    - `手动恢复 (0)`
    - `指定 Wi-Fi (1)`：当重新连接到白名单 SSID 的 Wi-Fi 时自动触发受控恢复。
    - `公网 IP 匹配 (2)`：通过当前 Wi-Fi 查询公网 IPv4/IPv6（默认 `ipify` 或自定义接口），与设定的期望公网 IP 匹配后自动恢复 VoWiFi。

### 2.3 状态页：目标与实测比对及诊断导出
- 按卡槽与系统全局实时拉取并对比 **目标设定值 vs 系统/基带实测值**（`StatusViewModel` / `StatusComparison`）：
  - **蜂窝搜索**：配置开关、系统实测 Radio Power、待机图标模式。
  - **Wi-Fi 通话**：WFC 用户开关、系统注册状态、高通 `ext` 绑定状态与受控激活步骤。
  - **国家码**：当前目标策略、基带动态/存储/EFS 国家码、SIM 卡国家码。
  - **IMS 能力**：基带总开关、缓存值、本地/漫游能力掩码，以及通过 `dumpsys` / HAL 实时解析的已注册 IMS 服务矩阵（`ImsNetworkQuery` / `ImsServiceStatus`）。
  - **数据与断网保护**：当前保护级别、触发卡、自动恢复模式、当前 Wi-Fi SSID 与暂停恢复状态。
- 支持一键导出 **精简摘要** 或 **完整诊断报告**（复制到剪贴板或分享），便于排查基带与 Hook 状态。

---

## 3. 项目目录与代码架构

```text
SimControl-module/
├── AndroidManifest.xml          # 应用清单：声明 MainActivity、CoordinatorService、ConfigProvider 及 Xposed 元数据
├── build.py                     # 纯 Python 自动化构建脚本（运行主机单测 + javac + d8 + aapt2 + zipalign + apksigner）
├── README.md                    # 项目说明文档
├── libs/
│   └── xposed-api-82.jar        # Xposed Bridge API 82 编译依赖（compileOnly）
├── assets/
│   ├── xposed_init              # Xposed 入口类声明：io.github.wificalling.simcontrol.HookEntry
│   ├── country-reader/
│   │   └── firmware.sha256      # 目标基带固件 17 个分片镜像的 SHA-256 校验基线
│   └── native/                  # 预编译的 ARM64 原生基带工具二进制（由 NativeTools 解压调用）
│       ├── efs                  # 读取基带 EFS 国家码
│       ├── ram0                 # 读写卡槽 0 基带 RAM 国家码
│       ├── ram1                 # 读写卡槽 1 基带 RAM 国家码
│       └── sms-flags            # 读写基带 IMS 短信能力与掩码标志
├── native/                      # 原生工具 C 源码与基带单元测试
│   ├── country/
│   │   ├── geo-country-reader.c # DIAG/RAM 国家码读写实现（编译为 ram0 / ram1）
│   │   └── efs-country-reader.c # DIAG/EFS 国家码读取实现（编译为 efs）
│   └── sms/
│       ├── backend.c            # IMS 短信与能力掩码 DIAG 工具入口（编译为 sms-flags）
│       ├── core.h               # 短信标志位与内存包协议解析核心逻辑
│       ├── firmware.h           # 基带固件特征与偏移定义
│       └── tests/               # 原生层 C 单元测试与设备读取脚本
├── res/
│   └── values/
│       └── styles.xml           # 界面主题样式定义
├── src/io/github/wificalling/simcontrol/
│   ├── HookEntry.java           # Xposed 入口分发器（按包名分发至 PhoneRuntime / SystemUI / ImsCountryHook）
│   ├── Contract.java            # 全局常量、Provider Authority、Settings.Global 键名与机型固件契约
│   ├── ConfigProvider.java      # 运行在 Direct Boot (user_de) 的跨进程配置与状态中心 ContentProvider
│   ├── Store.java               # 客户端配置读写与 RPC 调用封装
│   ├── PhoneRuntime.java        # com.android.phone 进程核心逻辑（射频控制、WFC 门控、数据切换、方案 A 国家码 Hook）
│   ├── ImsCountryHook.java      # org.codeaurora.ims 进程内国家码 Hook
│   ├── StatusIcons.java         # com.android.systemui 状态栏双卡信号与飞行图标定制
│   ├── IconPolicy.java          # 状态栏图标可见性与映射纯逻辑策略
│   ├── Coordinator.java         # VoWiFi 受控激活、关闭、保护暂停与自动恢复编排器
│   ├── CoordinatorService.java  # 后台前台服务与网络/广播监听守护
│   ├── NativeTools.java         # Root Shell 执行与 assets/native 二进制释放调用封装
│   ├── CountryPolicy.java       # VoWiFi 国家码与方案 A 网络国家码解析纯逻辑策略
│   ├── CallRepairPolicy.java    # 历史通话记录号码重格式化、E.164 归一化与修复判定纯逻辑策略
│   ├── HistoryRepair.java       # 历史通话记录扫描与修复 Root 调度器（支持 su -mm 全局命名空间执行）
│   ├── HistoryRepairCli.java    # 运行在 Root app_process 下的 SQLite 通话记录与 Google 电话缓存修复工具
│   ├── AttributionSheets.java   # 首页每卡底部的“地区设置”与“重设历史”弹窗 UI 及交互实现
│   ├── MainActivity.java        # 主界面（首页 / VoWiFi / 状态 三个主选项卡）
│   ├── Ui.java                  # 卡片式 UI 组件、徽章与布局构建辅助类
│   ├── VowifiTab.java           # VoWiFi 选项卡视图构建与交互
│   ├── VowifiViewModel.java     # VoWiFi 选项卡状态模型
│   ├── StatusTab.java           # 状态选项卡视图构建与诊断导出
│   ├── StatusViewModel.java     # 状态页各项指标的目标/实测组装模型
│   ├── StatusComparison.java    # 目标状态与实测状态的一致性判定逻辑
│   └── ...                      # 其余策略与状态支撑类（Policy, SmsModel, SmsActivation, PublicIp 等）
└── tests/                       # 12 组无需 Android 设备即可在主机运行的纯 Java 单元测试套件
    ├── NetworkCountryRepairTest.java
    ├── CountryPolicyTest.java
    ├── PolicyTest.java
    ├── IconPolicyTest.java
    ├── StatusComparisonTest.java
    └── ...
```

---

## 4. 构建与打包指南

项目采用零 Gradle 依赖的纯 Python 构建脚本 `build.py`，在打包前会自动编译并运行 `tests/` 下的全部 **12 组纯 Java 单元测试**，测试全部通过后才会编译 DEX 并签名生成 APK。

### 4.1 环境要求
- **Python**：3.8 及以上
- **JDK**：JDK 11 或 JDK 17（脚本统一使用 `--release 11` 编译字节码）
- **Android SDK**：需具备 `platforms/android-30/android.jar` 与 `build-tools/34.0.0`（或兼容版本，包含 `d8`、`aapt2`、`zipalign`、`apksigner`）
- **NDK（可选）**：仅在重新编译 `native/` 下 C 源码时需要；仓库 `assets/native/` 已内置预编译好的 ARM64 二进制，常规构建可直接使用 `--skip-native`

### 4.2 构建命令示例

如果工具链位于默认父级目录，可直接运行：
```bash
python build.py --skip-native --release
```

如果在自定义环境中构建，可通过命令行参数显式指定 JDK、Android SDK 与签名密钥路径：
```powershell
python -X utf8 build.py `
  --jdk "C:\Program Files\Android\Android Studio\jbr" `
  --build-tools "C:\Users\<User>\AppData\Local\Android\Sdk\build-tools\34.0.0" `
  --sdk-jar "C:\Users\<User>\AppData\Local\Android\Sdk\platforms\android-30\android.jar" `
  --ks "path\to\local-debug.jks" `
  --work "path\to\work" `
  --skip-native `
  --release
```

构建成功后：
1. 生成的 APK 输出至父级目录 `../SimControl.apk`。
2. 构建摘要与包体积报告输出至父级目录 `../build-report.json`。

---

## 5. 安装、激活与日常使用说明

### 5.1 首次安装或更新
1. **安装 APK**：
   ```bash
   adb install -r SimControl-v1.0-test15-release.apk
   ```
2. **启用 LSPosed 模块**：
   - 打开 **LSPosed 管理器** ➔ 进入 **SimControl** 模块页面。
   - 启用模块，并确认勾选 **电话服务 (`com.android.phone`)**、**系统界面 (`com.android.systemui`)**、**`org.codeaurora.ims`** 三个作用域。
3. **授予 Root 权限**：
   - 打开 **Magisk / KernelSU**，在超级用户列表中为 **SimControl** 开启 Root 授权。
4. **重启系统**：
   - 首次激活或更新涉及 `com.android.phone` / `org.codeaurora.ims` Hook 逻辑后，请**重启手机**以使系统进程加载最新 Hook。

### 5.2 配置双卡蜂窝、VoWiFi 与号码归属地修正
1. **基础双卡策略（首页）**：
   - 打开 SimControl **首页**，开启顶部 **启用双卡控制**。
   - 按需设置 **卡 1** 与 **卡 2** 的 **蜂窝搜索** 和 **Wi-Fi 通话** 开关。
2. **持久修正网络国家码（方案 A）**：
   - 在首页对应 SIM 卡（例如关闭蜂窝仅开 VoWiFi 的境外卡）底部点击左侧 **地区设置**。
   - 保持 **启用网络国家码修正（方案 A）** 开启。
   - 将该卡模式设为 **关蜂窝时自动修正（推荐）**（或对需要强制覆写的卡设为 **始终强制指定国家码**），并在国家码输入框中填入 2 位 ISO 国家码（如英国填 `GB`，留空则自动跟随该卡 SIM/VoWiFi 国家码）。
   - 点击 **保存并立即生效**，弹窗顶部的 `系统实测 (PhoneInterfaceManager)` 与 `系统 country_detector` 会即时更新为目标国家码，且重启手机后自动保持。
3. **修复旧通话记录归属地**：
   - 在首页对应 SIM 卡底部点击右侧 **重设历史** 按钮。
   - 确认目标国家码（如 `GB`），点击 **扫描可修复记录** 查看受影响的旧通话记录条数与前后对比预览。
   - 确认无误后点击 **一键修复并备份**，模块将自动备份原数据库、修正历史通话记录的国家码与标准号码格式，并清理 Google 电话缓存。
