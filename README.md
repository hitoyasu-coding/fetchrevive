# ReFetch — HTC Fetch 复活方案

一个面向 Android 12+ 的 **HTC Fetch 复活方案**：让已停产的 Fetch 蓝牙防丢器在现代 Android 上继续使用。项目基于 HTC 官方公开的 BLE GATT 协议实现核心功能，并非官方产品，与 HTC 无关联。

> **地图服务现状**：目前**仅尝试接入高德地图（Key 需自行申请）**，尚未适配 Google Maps、百度地图等其他地图服务。地图相关功能（最后已知位置、标准/卫星图切换）依赖高德 Key；蓝牙查找核心功能不依赖任何地图服务，无需 Key 即可使用。

功能：

- **多设备**：扫描并同时连接多个 Fetch，按 MAC 地址独立管理，可各自重命名
- 就近扫描与连接 Fetch
- 手机端一键让 Fetch 蜂鸣（找钥匙）
- 按下 Fetch 按钮触发普通通知音/振动（尊重系统静音与勿扰）
- RSSI 接近提醒（离开过远时通知；**回到范围走小米/OPPO 推送通道**）
- 连接后按前台/后台、省电模式与热状态自适应刷新电量与 RSSI，首页和设备详情实时显示
- 连接时记录手机当前位置，并在高德地图上显示“最后已知位置”；短时间内复定位置，减少 GPS 唤醒
- 内置小孩、钥匙、猫咪、狗狗、背包、钱包、行李、自行车、汽车、雨伞等常用物品预设与开源矢量图标

UI 参考 Apple「查找」/ Google「Find My Device」、小米「查找设备」和 Samsung Find 的信息架构：全屏地图、悬浮设备面板、设备详情大地图、播放声音/重命名/移除等操作；视觉采用 **COUI-Kit**（社区开源的 ColorOS 17 风格 Jetpack Compose 组件库，非 OPPO 官方 SDK）与 **Mochi Compose** 液态玻璃。

---

## 1. 协议依据（HTC 官方公开文档）

| 功能 | Service UUID | Characteristic UUID |
| --- | --- | --- |
| 让 Fetch 响铃 | `00001802-0000-1000-8000-00805F9B34FB` | `00002A06-0000-1000-8000-00805F9B34FB`，写入 `1`/`2` |
| 电池电量 | `0000180F-0000-1000-8000-00805F9B34FB` | `00002A19-0000-1000-8000-00805F9B34FB` |
| 按键找手机 | `0daa5375-02d3-4b47-b6b7-53408ff159e5` | `1daa5375-02d3-4b47-b6b7-53408ff159e5`，Notify |

参考：HTCdev OpenSense SDK — HTC Fetch BLE 文档。

---

## 2. 构建环境

已验证的构建组合：

- Temurin JDK 21
- Gradle 9.6.0 + AGP 9.4.1
- Android SDK Platform 37.0 + Build Tools 37.0.0
- 最低 Android 12（API 31），目标 API 37

首次构建前，按下一节配置 `local.properties`。之后命令行构建：

```bash
gradle -p FetchRevive assembleDebug      # 开发包
gradle -p FetchRevive assembleRelease    # 发布包
```

产物位于 `app/build/outputs/apk/{debug,release}/`。若 `local.properties` 未配置发布签名，两个构建变体都会使用系统默认 debug 签名，仍可安装运行。

---

## 3. 配置高德地图 Key（必读）

本项目的源码**不包含任何高德 Key**。每个使用者都需要用自己的高德账号申请 Key——这既是高德平台的要求（一个 Key 只能绑定一个应用），也避免共享 Key 导致的配额盗用与封禁。

### 3.1 申请步骤

1. 注册/登录 [高德开放平台](https://lbs.amap.com/)，进入 [控制台](https://console.amap.com/)。
2. 在「应用管理 → 我的应用」点击「创建新应用」，应用类型任选。
3. 在新应用下点击「添加 Key」，服务平台选择 **Android 平台 SDK**。
4. 填写：
   - **PackageName（包名）**：`com.example.fetchrevive`（与源码 `applicationId` 一致；若你改了包名，这里也要同步改）
   - **发布版安全码 SHA1**：你自己签名证书的 SHA1
   - **调试版安全码 SHA1**：调试证书的 SHA1
5. 勾选服务条款，提交后复制生成的 Key。

### 3.2 获取签名证书的 SHA1

**发布版**（使用你自己的 keystore）：

```bash
keytool -list -v -keystore 你的keystore.jks -alias 你的别名
```

**调试版**（系统默认 debug 证书）：

```bash
keytool -list -v -keystore ~/.android/debug.keystore \
  -alias androiddebugkey -storepass android -keypass android
```

> Windows 用户把 `~` 换成 `%USERPROFILE%`，例如 `%USERPROFILE%\.android\debug.keystore`。

### 3.3 让 Key 生效（两种方式，任选其一）

**方式 A：构建时注入（推荐）**

复制 `local.properties.example` 为 `local.properties`，填入：

```properties
sdk.dir=你的Android SDK路径
AMAP_KEY=你申请到的高德Key
```

重新构建即可。Key 会编译进 APK，安装后地图与定位直接可用。

**方式 B：运行时填写**

不配置 `AMAP_KEY` 也能编译。安装后在 App 的「设置 → 高德地图 Key」中粘贴你的 Key 并保存，运行时通过 `MapsInitializer.setApiKey` 与 `AMapLocationClient.setApiKey` 注入，无需重新编译。清除后地图与定位失效，但蓝牙功能不受影响。

> `local.properties` 已被 `.gitignore` 排除，不会被提交。若你是从公开仓库克隆的，里面不含任何 Key，请按本节自行申请。
>
> 若定位失败，运行日志会显示高德错误码与说明，可据此检查 Key 类型、包名、SHA-1、网络和定位权限。

## 4. 配置推送（小米 / OPPO）

工程使用友盟 U-Push 作为统一推送层，并通过 `xiaomi-umengaccs` / `oppo-umengaccs` 走厂商系统通道。

1. 分别在 [友盟推送](https://message.umeng.com/)、小米开放平台、OPPO 开放平台创建应用，拿到：
   - 友盟 AppKey 与 Umeng Message Secret
   - 小米 AppID 与 AppKey
   - OPPO AppKey 与 MasterSecret
2. 编辑工程根目录 `local.properties`（复制自 `local.properties.example`），填入：

```properties
UMENG_APPKEY=...
UMENG_MESSAGE_SECRET=...
UMENG_CHANNEL=FetchRevive
XIAOMI_APP_ID=...
XIAOMI_APP_KEY=...
OPPO_APP_KEY=...
OPPO_APP_SECRET=...
PUSH_BACKEND_URL=https://your-server.example.com/push
```

3. `PUSH_BACKEND_URL` 是你的服务端接口；“回到范围”事件会 POST 以下 JSON：

```json
{
  "event": "return_to_range",
  "deviceName": "钥匙串",
  "deviceToken": "友盟 deviceToken",
  "provider": "xiaomi | oppo | umeng",
  "title": "钥匙串 回到范围",
  "body": "钥匙串 已重新进入蓝牙范围"
}
```

4. 服务端拿到 `deviceToken` 后调用友盟/厂商推送 API 下发通知。未配置友盟凭证或未配置 `PUSH_BACKEND_URL` 时，事件会自动回退为本地通知，功能不会丢失。

> 厂商推送凭证写入 `local.properties`，该文件已被 `.gitignore` 排除，不会提交到公开仓库。

---

## 5. 运行

1. 用 Android Studio 打开 `FetchRevive` 目录
2. 同步 Gradle
3. 连接手机，点击运行
4. 首次启动会申请蓝牙、定位、通知权限
5. 按第 3 节配置高德 Key（构建注入或运行时填写），否则地图与定位不可用
6. 在 **物品** 标签点击 **扫描**；发现的每个 Fetch 会自动加入清单并默认命名为 `Fetch 1`、`Fetch 2`…
7. 进入某个设备详情，可 **重命名**、**播放声音**、**刷新位置**，并单独设置“按下设备时手机响铃”和“离开提醒”
8. 在 **地图** 标签查看所有设备的最后位置；点击地图标记可打开对应设备详情

---

## 6. 已知限制

- **不是 AirTag**：原 Fetch 没有 GPS/蜂窝/UWB，无法接入 Find My 或 Find My Device 众包网络；“地图定位”记录的是手机在连接时的位置。
- **地图仅支持高德**：目前只接入高德地图（需自行申请 Key），未适配 Google Maps / 百度地图等；无 Key 时地图和定位不可用，但蓝牙查找核心功能不受影响。
- **COUI-Kit 为预览版**：API 可能变化；若编译失败，优先核对 `io.github.itoseo:coui:0.0.1-alpha11` 与 Compose BOM 版本。
- **OEM UI 说明**：COUI-Kit 是社区复刻库，与 OPPO 无官方关联；同样如需 HyperOS 风格，可替换为 `compose-miuix-ui/miuix`。
- **iOS 不支持**：HTC 原生支持仅存在于旧版 Android/HTC Sense。
- **推送需服务端**：真正的厂商推送下发必须由服务端调用友盟/厂商 API；App 内只负责注册与接收，未配置服务端时使用本地通知回退。
- **响铃尊重系统设置**：按键提醒使用普通通知音与振动，不再强制绕过静音/勿扰。

---

## 7. Android 17 适配与图标

- **Edge-to-edge**：`enableEdgeToEdge()` + 透明状态栏/导航栏，内容绘制到系统栏下方。
- **系统栏对比度**：`SystemBars` 根据当前深浅主题动态设置状态栏与手势导航条图标明暗，避免 Android 15+ 的对比度限制。
- **底部手势条**：液态玻璃底栏直接覆盖在地图内容之上，仅对自身应用 `navigationBarsPadding()`；正文不再被不透明 Scaffold 底栏截断，地图可一直绘制到导航栏下方。
- **预测式返回**：Manifest 启用 `enableOnBackInvokedCallback`；Android 13+ 使用 `PredictiveBackHandler` 收集手势进度并预览返回，Android 12 回退到 `BackHandler`。
- **自适应图标**：`mipmap-anydpi-v26` 只配置 background / foreground 两层，移除 monochrome 层，系统主题图标不再出现笔画镂空。非主题图标为白色底 + G4 连续曲率黑色主体 + 白色圆体 `Fetch`。通知小图标按 24dp 画布与 22dp 图形区规范绘制。
- **大屏规范**：宽度 < 600dp 使用悬浮液态玻璃底栏；平板/大屏统一使用右下角小窗，左侧仅保留紧凑导航轨道；左栏与右窗底部对齐并避开系统任务栏。所有面板横条加高至 38dp，可点击或拖动展开/收起。
- **G2 连续圆角与同心圆**：主要窗口、卡片和选中态使用 Kyant0 `RoundedRectangle(..., Continuous)`；嵌套容器按“外半径 = 内半径 + 间距”设置，例如导航轨道 28 / 选中项 22、底栏 34 / 选中项 26。
- **Kyant0 液态玻璃**：使用 `io.github.kyant0:backdrop:1.0.6` 的 `CanvasBackdrop` + `drawBackdrop`，在悬浮面板上应用真实的高斯模糊、折射和高光。地图仍直接绘制，不套 `graphicsLayer`；玻璃采样来自约 10fps 的地图截图，避免黑屏/崩溃。小米和三星设备额外尝试系统私有背景模糊接口，失败时静默回退到应用内实色。
- **可拖拽面板**：手机端底部面板的横条可上下拖动或点击，在展开与收起两档之间切换；平板端侧边面板保持固定。
- **首页地图背景**：参考小米「查找设备」和 Samsung Find，首页以全屏大地图为背景，手机端设备列表为底部悬浮卡片，平板端为左侧玻璃导航与双栏详情；顶部使用透明渐变，地图跟随系统深浅色切换高德日间/夜间图层。
- **自适应省电**：`PowerProfile` 使用 Android 公开的省电模式、热状态、屏幕状态和低内存设备标记调节 BLE 扫描、RSSI/电量遥测、定位和玻璃模糊；该策略在高通与天玑平台均由系统统一提供，不依赖厂商私有接口。省电或温控时关闭模糊截图并降低遥测频率。
- **覆盖安装**：所有新版本继续使用同一发布 keystore 签名，可直接覆盖安装。只有从早期 Android Debug 签名版本升级时需要卸载一次，此后不再变更签名。
- **包体积**：仅保留 `arm64-v8a` 原生库，去掉高德 SDK 的 32 位副本，安装包从约 117 MB 降至约 93 MB。
- **开源声明**：设置页提供开源组件清单与项目地址。常用物品图标来自 Mochi 内置 Ionicons（MIT），图标字体 Quicksand 使用 SIL OFL。
- **常驻通知**：连接通知不再强制 ongoing，可左右划掉；划掉时停止后台扫描并移除前台服务，避免扫描在用户不知情时继续耗电。

---

## 8. 目录结构

```
FetchRevive/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/wrapper/gradle-wrapper.properties
└── app/src/main/
    ├── AndroidManifest.xml
    └── java/com/example/fetchrevive/
        ├── FetchApp.kt
        ├── MainActivity.kt
        ├── ble/
        │   ├── FetchBleManager.kt
        │   └── FetchForegroundService.kt
        ├── location/
        │   ├── AmapLocator.kt
        │   └── LastLocationStore.kt
        ├── devices/
        │   └── DeviceStore.kt
        ├── push/
        │   └── PushManager.kt
        ├── power/
        │   └── PowerProfile.kt
        ├── settings/
        │   ├── AppSettingsStore.kt
        │   └── AmapKeyManager.kt
        ├── ui/
        │   ├── AppTheme.kt
        │   ├── AmapMapView.kt
        │   ├── HomeScreen.kt
        │   └── SystemBars.kt
        └── util/
            └── Permissions.kt
```
