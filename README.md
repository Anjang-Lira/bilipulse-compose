# BiliPulse Compose（原生 Android 分叉）

把 BiliPulse 的界面从 WebView + `@material/web` 换成 **Jetpack Compose Material 3**。
UI 与数据层彻底解耦：界面全部由 `androidx.compose.material3` 第一方组件绘制，
B 站 / 兽频道的数据仍由一个不可见的内置 WebView 抓取。

- 包名：`com.lira.bilipulse.cmp3`（与 Web 版 `…md3e` 并存安装）
- 版本：**1.0.1 / versionCode 2**
- minSdk 26 / targetSdk 34 / compileSdk 34
- 签名：沿用 `keystore/bilipulse.jks`，SHA-256 `9450f1f9…57ae8`

## 1. 架构

```
app/src/main/java/com/lira/bilipulse/
├── FetchEngine.java    抓取层（1574 行逻辑原样保留，仅去掉 UI 出口）
├── LoginActivity.java  内置浏览器登录页（扫码登录 B 站 / 兽频道）
└── cmp3/
    ├── MainActivity.kt ComponentActivity + Scaffold + 导航 + 对话框
    ├── AppState.kt     单向数据流状态（Engine → State → Compose）
    ├── data/Models.kt  payload / 兽频道 JSON 解析
    └── ui/
        ├── Theme.kt    完整 light/dark ColorScheme（Google 蓝 M3）
        ├── Common.kt   RemoteImage / StatCard / SectionCard / Chip
        ├── Charts.kt   LineChart / Donut / BarRow / CompareBar（Canvas 自绘）
        ├── Pages.kt    总览 / 视频 / 粉丝 / 数据
        └── PagesFs.kt  兽频道三页 / 总数据 / 设置
```

**UI 与抓取怎么衔接**：原 `MainActivity` 里 12 处 `runJs("window.BiliApp.onXxx(...)")`
换成 `FetchEngine.Listener` 的 Java 回调；界面 WebView 整个删除，只保留抓取用的
`probe` WebView，由 Compose 里一个 1dp、alpha 0.01 的 `AndroidView`（`FrameLayout`）挂载。
`probe` 自身 layout 尺寸仍是 1180×900dp 的桌面视口，所以 B 站空间页不会切成窄屏 DOM，
原来的桌面选择器一个都不用改。

## 2. 组件对照（全部是官方组件）

| 位置 | 组件 |
|---|---|
| 顶栏 | `TopAppBar` + `TopAppBarDefaults.topAppBarColors` |
| 宽屏导航（≥840dp） | `NavigationDrawer` + `NavigationDrawerItem`（选中药丸 = `secondaryContainer`） |
| 中屏（≥600dp） | `NavigationRail` + `NavigationRailItem` |
| 窄屏 | `NavigationBar` + `NavigationBarItem`，抽屉 = `ModalNavigationDrawer` + `ModalDrawerSheet` |
| 卡片 | `Card` + `CardDefaults.cardColors` |
| 设置项 | `SingleChoiceSegmentedButtonRow` / `SegmentedButton`、`Switch`、`OutlinedTextField`、`RadioButton` |
| 弹窗 / 提示 | `AlertDialog` / `SnackbarHost` + `SnackbarHostState` |
| 加载 | `LinearProgressIndicator` / `CircularProgressIndicator` |
| 分隔 | `HorizontalDivider` / `VerticalDivider` |

图表官方没有组件，按 M3 数据可视化规范自绘：折线 = `Canvas` + `Path` + 24% 面积渐变，
环形 = `drawArc`（圆角端点，环宽 14dp），条形 = 布局按比例填充。

## 3. 构建

```bash
export JAVA_HOME=/home/user/tools/jdk
export ANDROID_HOME=/home/user/tools/android
export GRADLE_USER_HOME=/home/user/tools/gradle-home

cd BiliPulse-Compose
/home/user/tools/gradle/bin/gradle :app:assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

工具链：Gradle 8.11.1 · AGP 8.7.3 · Kotlin 2.0.21 · Compose BOM 2024.09.03 · JDK 17。
首次构建要联网拉依赖，之后增量约 30 秒–1 分钟。

### 截图（Paparazzi，无需模拟器）

```bash
gradle :app:recordPaparazziRelease
# 输出：app/build/reports/paparazzi/release/images/
```

云主机没有 `/dev/kvm`，跑不了模拟器；Paparazzi 用 layoutlib 在 JVM 上渲染真实
Compose 界面，是这台机器上唯一能出截图的路径。测试代码见
`app/src/test/java/com/lira/bilipulse/cmp3/PreviewTest.kt`。

## 4. 版本记录

### 1.0.1（versionCode 2）
- **修复：点登录按钮闪退**。新工程清单只声明了 `MainActivity`，`LoginActivity`
  未注册，`startActivity` 抛 `ActivityNotFoundException`。已补声明，并给
  `launcher.launch()` 包了 try-catch，任何启动异常都只弹 Snackbar 不崩界面。
- 统计卡宽屏自适应 4 列、兽频道网格按 840/1200dp 分 3/4 列。

### 1.0.0（versionCode 1）
- 首次把界面整体换成 Compose Material 3；抓取层抽成 `FetchEngine`。

## 5. 已知限制

1. 拍照/下载等原来的 Web 版交互没有全部搬过来，目前只有展示与刷新。
2. 图片走 `FetchEngine.imageBytes()` 的 referer 代理 + `LruCache`，没有引入图片库。
3. 设置项（数据源模式、兽频道用户名、深色主题）与 Web 版共用同一个 `bp` 偏好文件。
4. 没有跑过真机；云主机无 KVM，UI 只能靠 Paparazzi 渲染 + 静态审查验证。
