# 构建与测试

[返回首页](../README.md) · [数据与权限](PRIVACY.md)

## 环境

项目使用 Java 17 语言级别、Gradle 9.1.0、Android Gradle Plugin 9.0.0。编译和目标 SDK 为 36，最低系统为 API 26。无需本地服务器、学校账号配置文件或预先准备的课程数据。

- 使用 JDK 17、21 或 25，配置 `JAVA_HOME`。
- 安装 Android SDK Platform 36、Build Tools 36.0.0 和 Platform Tools。设置 `ANDROID_HOME` 指向 SDK 根目录。通过 Android Studio 生成的 `local.properties` 也可以指定 SDK。
- 首次运行需联网下载构建工具和插件。仓库提供 Gradle Wrapper，分发包的 SHA-256 已写入 [gradle-wrapper.properties](../gradle/wrapper/gradle-wrapper.properties)。

### Windows PowerShell

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
.\gradlew.bat :app:assembleRelease :app:lintRelease
```

### macOS 或 Linux

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
./gradlew :app:assembleRelease :app:lintRelease
```

| 产物 | 路径 |
| --- | --- |
| 调试版 | `app/build/outputs/apk/debug/app-debug.apk` |
| 离线测试 APK | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` |
| 未签名发布版 | `app/build/outputs/apk/release/app-release-unsigned.apk` |
| 静态检查报告 | `app/build/reports/lint-results-debug.html` |

发布版需用自己的证书签名。仓库不包含签名密钥。使用不同证书构建的同包名 APK 不能相互覆盖。测试请使用独立的空白模拟器。

## 离线测试

### 网页识别

需要 Python 3.9 以上和 Chrome、Edge 或 Chromium。若无法自动定位浏览器，请将环境变量 `BROWSER_TEST_EXE` 设置为浏览器可执行文件路径。

```sh
python tests/test_portal.py
```

测试将生产脚本放进本地构造的 HTML 页面，使用独立临时浏览器配置。页面禁止网络请求与表单提交。正常输出为 `check-in PASSED 89` 和 `school PASSED 18`，覆盖日期、页面来源、学号变化、教学周、课程详情、打卡窗口和重复提交保护。

### Android 模拟器

构建调试版和离线测试 APK。以下命令假定只连接了一台全新的 Android 模拟器。若连接了多个设备，请给每条 `adb` 命令加上 `-s 模拟器序列号`。

```sh
adb install -t -r app/build/outputs/apk/debug/app-debug.apk
adb install -t -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w io.github.shizhenio.zonenan.test/io.github.shizhenio.zonenan.CalendarCheck
```

结果应包含 `PASSED 6034 scheduling checks, 19 calendar checks`。测试使用虚构账号标识，不会登录或提交校方打卡。它会拒绝在真实设备、已同步课表或已有备份的环境中运行。

如果还想预览示例课表，运行以下命令。此模式只用于空白模拟器，会额外验证加密落盘、重新加载和备份恢复，并在模拟器中留下示例课表。预期结果为 23 项课表检查通过。

```sh
adb shell am instrument -w -e demo true io.github.shizhenio.zonenan.test/io.github.shizhenio.zonenan.CalendarCheck
adb shell am start -n io.github.shizhenio.zonenan/.MainActivity
```

测试代码位于 `app/src/androidTest`，示例数据不进入发布版。离线测试验证程序逻辑，学校在线服务、设备后台策略和定位结果仍需在实际环境中确认。

## 源码导航

原生代码位于 [app/src/main/java/io/github/shizhenio/zonenan](../app/src/main/java/io/github/shizhenio/zonenan)，网页适配脚本位于 [app/src/main/assets](../app/src/main/assets)。

| 范围 | 主要文件 |
| --- | --- |
| 日程、交互与绘图 | `MainActivity`、`Ui`、`Art` |
| 课表解析、合并、加密与备份 | `Plan`、`SchoolData`、`Vault` |
| 学校网页与后台同步 | `CampusActivity`、`SchoolSync`、`CampusJob`、`school.js` |
| 桌面课表与时间更新 | `Widgets`、`Weekly`、三个 `Widget` 接收器和 `Tick` |
| 学校打卡页面与统计 | `DutyPage`、`CheckinActivity`、`DutyState`、`checkin.js` |
| 定时执行和结果通知 | `AutoSettingsActivity`、`AutoDuty`、`AutoDutyService`、`AutoPortal`、`AutoFlow`、`DutyReports`、`auto-duty.js` |

## 适配新学期

先核对学校校历、周一日期、总周数、上课节次和个人中心网页，再更新 [SchoolData.java](../app/src/main/java/io/github/shizhenio/zonenan/SchoolData.java) 中的 `TERM`、`FIRST`、`COUNT` 及必要的节次配置。页面结构发生变化时一并更新 `school.js` 和离线测试。现有合并逻辑会拒绝跨学期覆盖，向老版本用户发布前需要单独设计学期切换和数据迁移。
