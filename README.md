# ZoneNaN 课表

中南大学非官方 Android 和 iPhone 课表。直接在手机上登录学校，查看下一节课的教室与时间，把一周课程放在桌面上。完成首次同步后，断网也能查课。

**[下载 Android 安装包](https://github.com/shizhenio/ZoneNaN-kebiao/releases/tag/v1.3.0)** · **[iPhone 试用版](https://github.com/shizhenio/ZoneNaN-kebiao/releases/tag/ios-v1.3.0)** · [报告问题](https://github.com/shizhenio/ZoneNaN-kebiao/issues)

## iPhone

支持 iOS 17 及以上。使用学校网页登录，可按周同步、手动加课、标记停课、导出日历，并设置平安打卡提醒。定时打卡需要保持前台或在到点后 15 分钟内打开应用。学校回显确认后才显示成功。

- **独立版**适合个人签名，桌面页可预览组件，支持导出日历。
- **完整版**内含三种 WidgetKit 小组件，需为主应用和扩展配置同一个 App Group。

两个 IPA 均需自行签名。详见 [Windows 安装步骤、Xcode 工程与测试说明](ios/README.md)。

<p align="center">
  <img src="docs/ios/day.png" width="23%" alt="iPhone 日程和下一节课">
  <img src="docs/ios/week.png" width="23%" alt="整周课程与节次">
  <img src="docs/ios/widgets.png" width="23%" alt="应用内的桌面小组件预览">
  <img src="docs/ios/duty.png" width="23%" alt="校内住宿打卡与通知设置入口">
</p>

以上是 iPhone 模拟器截图，课程为虚构示例。

## Android

支持 Android 8.0 及以上。[构建与测试](docs/DEVELOPMENT.md) · [数据与权限](docs/PRIVACY.md)

<p align="center">
  <img src="docs/day.png" width="23%" alt="日程和下一节课">
  <img src="docs/week.png" width="23%" alt="按教学周浏览课程">
  <img src="docs/widgets.png" width="23%" alt="三种桌面课表小组件">
  <img src="docs/automatic.png" width="23%" alt="定时打卡时间和运行条件">
</p>

截图来自 Android 模拟器，课程、教室和教师均为测试示例。正式安装包不带课表或预设账号。

### 第一次使用

1. 在 [Android 发布页](https://github.com/shizhenio/ZoneNaN-kebiao/releases/tag/v1.3.0) 下载 `.apk` 文件。需要 Android 8.0 以上系统及可用的 Android System WebView。
2. 打开「直接登录学校查课」，在学校统一身份认证页登录。只在 `ca.csu.edu.cn` 输入学校凭据。首次同步会读取整个学期，随后可单独更新指定周。
3. 打开「桌面」，选择「今日课表」「下一节课」或「整周课表」。也可以长按手机桌面，从小组件列表中添加。
4. 仅使用打卡时，从初始页进入「每日打卡」即可。长按应用图标也能打开「平安打卡」。

**当前校历**为 2026–2027 学年第一学期，第 1 周从 2026 年 9 月 7 日开始，共 22 周。请确认学校个人中心选择了 `2026-2027-1`。其他学期需要先更新[校历参数](docs/DEVELOPMENT.md#适配新学期)。

### 日常使用

| 功能 | 操作 |
| --- | --- |
| 日程与周课表 | 左右滑动切换日期或教学周，搜索课程名、教师或教室，点课程查看详情。 |
| 学校同步 | 可同步本周和下周、指定周或全学期。自动检查间隔可选 15、30、60 或 120 分钟，实际执行时间由系统调度。 |
| 本机调整 | 可以把某次课标为停课或恢复上课。同步时保留已有的个人调整，遇到大幅变动时先核对，必要时可恢复上次备份。 |
| 桌面组件 | 今日课表可切到明天，整周课表可翻周，下一节课会跳过停课。同步后组件会刷新。 |
| 平安打卡 | 可查询今日状态、查看月度统计、设置每日提醒，或选择开启定时自动打卡。查课和查记录无需定位权限。 |

#### 定时打卡

自动打卡默认关闭。进入「打卡 → 定时自动打卡」，先查询当天校内住宿打卡状态，点时间设置每天的执行时间，按页面提示授权并确认。默认时间为北京时间 21:00，学校实际开放时段以当日页面为准。

应用在执行时使用手机真实位置，核对当天记录和学校开放时段。当天已有记录时跳过，结果不明时提示人工核实，避免重复提交。成功、失败和跳过都有结果通知。只想收到提醒时，单独打开「每日提醒」即可。

登录过期、系统限制后台运行、停用通知或学校网页改版都可能影响执行。请以学校最终记录为准。若同时装有多个版本，只在一处开启自动任务。

### 数据与兼容性

- 应用通过学校 HTTPS 网页工作，无需电脑端、个人服务器或额外的登录代理。
- 课表和上次备份使用 Android Keystore 与 AES-GCM 在本机加密。首次成功同步后绑定当前教务账号，避免其他账号覆盖课表。详见[数据保存与换号](docs/PRIVACY.md)。
- 开源版包名为 `io.github.shizhenio.zonenan`，与其他版本独立安装，登录与数据相互隔离。首次使用需重新同步。
- 目前只适配中南大学相关网页。项目不提供学校服务，也不代表学校或原 ZoneNaN 团队。

### 从源码运行

安装 JDK 17 或 21、Android SDK Platform 36 和 Build Tools 36.0.0，设置 `ANDROID_HOME` 后使用仓库内的 Gradle Wrapper。也可以用支持 Android Gradle Plugin 9.0 的 Android Studio 打开仓库根目录。

```bash
git clone https://github.com/shizhenio/ZoneNaN-kebiao.git
cd ZoneNaN-kebiao
./gradlew :app:assembleDebug
```

Windows PowerShell 使用 `.\gradlew.bat :app:assembleDebug`。产物位于 `app/build/outputs/apk/debug/app-debug.apk`。详见[开发文档与离线测试](docs/DEVELOPMENT.md)。

## 参考与许可

Android 版使用 Java 和原生 Android 组件，iPhone 版使用 SwiftUI、WebKit 和 WidgetKit。课表功能参考 [ZoneNaN 相关项目](https://github.com/Furinar/zonenan-server)，打卡流程参考 [barkure/csu_dk](https://github.com/barkure/csu_dk)。无需运行这两个项目。

本仓库自主编写的代码使用 [MIT License](LICENSE)。Gradle Wrapper 按其原有许可分发。提交反馈时请勿附带学号、密码、登录链接、Cookie、定位信息或未脱敏的课表。
