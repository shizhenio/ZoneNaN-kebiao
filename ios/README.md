# ZoneNaN 课表 · iPhone

中南大学非官方课表，支持 iOS 17 或更高版本。用 SwiftUI、WebKit 和 WidgetKit 实现。课表直接来自学校网页，首次同步后可以离线查看。

[下载 iOS 1.3.0 试用版](https://github.com/shizhenio/ZoneNaN-kebiao/releases/tag/ios-v1.3.0) · [Android 版](../README.md) · [手动构建](https://github.com/shizhenio/ZoneNaN-kebiao/actions/workflows/ios.yml)

<p align="center">
  <img src="../docs/ios/day.png" width="23%" alt="iPhone 日程和下一节课">
  <img src="../docs/ios/week.png" width="23%" alt="整周课程与节次">
  <img src="../docs/ios/widgets.png" width="23%" alt="应用内的桌面小组件预览">
  <img src="../docs/ios/duty.png" width="23%" alt="校内住宿打卡与通知设置入口">
</p>

截图来自 iPhone 17 模拟器，使用虚构课表。第三张是应用内预览。另见[首次打开](../docs/ios/welcome.png)、[学校同步](../docs/ios/sync.png)和[深色日程](../docs/ios/night.png)。

## 选一个版本

[下载独立版 IPA](https://github.com/shizhenio/ZoneNaN-kebiao/releases/download/ios-v1.3.0/ZoneNaN-1.3.0-Standalone-Unsigned.ipa) · [下载完整版 IPA](https://github.com/shizhenio/ZoneNaN-kebiao/releases/download/ios-v1.3.0/ZoneNaN-1.3.0-Full-Unsigned.ipa) · [SHA-256 校验](https://github.com/shizhenio/ZoneNaN-kebiao/releases/download/ios-v1.3.0/SHA256SUMS.txt)

两个 IPA 均未签名，须用自己的 Apple 账号在本地完成签名才能安装。没有 TestFlight 邀请或 App Store 版本。

| 文件名中的标记 | 包含的功能 | 适合的安装方式 |
| --- | --- | --- |
| `Standalone` | 日程、周课表、学校同步、停课与加课、搜索、打卡、通知、导出日历。桌面页提供小组件预览。 | Windows 自签，或在 Mac 上选择 `ZoneNaNStandalone` |
| `Full` | 独立版的全部功能，另含下一节课、今日课表和整周课表三种小组件 | 用支持 App Groups 的开发团队在 Xcode 中运行 `ZoneNaN` |

两版使用不同的应用标识符，首次使用都需单独登录。请只在一台设备、一个版本中开启定时打卡。

### 在 Windows 上安装独立版

1. 下载发布页的 `ZoneNaN-1.3.0-Standalone-Unsigned.ipa`。可在 PowerShell 运行 `Get-FileHash .\ZoneNaN-1.3.0-Standalone-Unsigned.ipa -Algorithm SHA256`，和同页的 `SHA256SUMS.txt` 对比。
2. 如已有能用个人账号签名的工具，直接导入独立版。也可参考 [AltServer 的 Windows 安装说明](https://faq.altstore.io/altstore-classic/how-to-install-altstore-windows)连接并信任 iPhone。支持该命令的版本可以按住 Shift 点击托盘图标，在[本地 IPA 菜单](https://faq.altstore.io/release-notes/altserver)选择文件。
3. 只在自己的签名环境中完成 Apple 账号授权。按 iPhone 的系统提示信任开发者并启用[开发者模式](https://developer.apple.com/documentation/xcode/enabling-developer-mode-on-a-device)。按 Apple 的说明，Xcode 个人团队的描述文件在签发后 7 天到期，届时需要重新签名安装。详见 [Apple 账号说明](https://developer.apple.com/help/account/basics/about-your-developer-account/)。

这里的 Windows 步骤供自行签名时参考。第三方签名、真实设备和特定 Apple 账号的兼容性仍需在本机确认。

### 在 Mac 上用 Xcode 安装

克隆整个仓库。两个平台共用 `app/src/main/assets` 下的三份网页识别脚本，只拷贝 `ios` 目录会缺少这些文件。

```bash
git clone https://github.com/shizhenio/ZoneNaN-kebiao.git
cd ZoneNaN-kebiao
open ios/ZoneNaN.xcodeproj
```

1. 在 Xcode 的 Settings → Accounts 登录本人 Apple 账号。需要安装真机时，新建本地文件 `ios/Support/Signing.xcconfig`，替换下面两个示例值。此文件已加入忽略列表。
2. 选择 `ZoneNaNStandalone` 或 `ZoneNaN` 方案，连接 iPhone，在 Signing & Capabilities 里确认签名团队及自动管理签名。
3. 完整版还需要为主应用和扩展注册同一个 App Group，保持其值等于 `group.$(BASE_ID)` 展开后的字符串。应用标识符是 `$(BASE_ID)` 和 `$(BASE_ID).widgets`。确保两份描述文件都包含该组，且应用和扩展中 `WidgetGroup` 的值一致。[Apple 共享组说明](https://developer.apple.com/documentation/xcode/configuring-app-groups)
4. 选择设备并按 ⌘R。[Apple 真机运行说明](https://developer.apple.com/documentation/xcode/running-your-app-on-simulated-or-physical-devices)

```xcconfig
BASE_ID = com.example.mycampus
TEAM_ID = ABCDE12345
```

若只是运行模拟器，无需 Apple 账号。共享组权限不足时可以先运行独立版。

## 第一次使用

- **课表**　初次可点「先看看示例课表」查看虚构课程，示例不会写入真实课表。退出示例后，点「直接登录学校查课」。只在学校统一身份认证页 `ca.csu.edu.cn` 输入学校账号。保持应用在前台，等到同步完成。
- **学期**　当前适配 `2026-2027-1`，第 1 周始于 2026 年 9 月 7 日，共 22 周。按北京时间计算，每天 6 个大节。请在学校个人中心选好该学期。其他学期需要在 [Core/Calendar.swift](Core/Calendar.swift) 调整校历并更新测试。
- **调整**　点课程可暂停或恢复某一次课，点加号可录入单双周课程。切换到学校原表可对照。课表大幅减少时，需要在同步页手动确认并保留上次备份。换账号前请先导出日历，再清除本机数据。
- **更新**　「同步」页可刷新本周和下周、所选周或全学期。开启自动同步后，回到前台时检查近期课表，5 分钟内不重复。持续使用时可选 15、30、60、120 分钟检查一次。登录过期后需手动重新认证。
- **小组件**　完整版先打开一次主应用并保存课表。长按主屏幕空白处，选择添加小组件，搜索 ZoneNaN。小号跳转下一节课所在日期，中号显示当天课程并可切换明天，大号支持翻周。扩展使用本机课表按日期及上下课时间安排时间线，[实际刷新时间由 WidgetKit 管理](https://developer.apple.com/documentation/widgetkit/keeping-a-widget-up-to-date)。独立版可导出一次性 `.ics` 文件，后续调课需重新导出。

## 平安打卡与通知

1. 打开「打卡」，登录学校智慧学工，先点「查询今日状态」。学校需要位置时，允许网页使用设备的真实定位。也可以直接打开学校打卡页手动处理。
2. 「时间与通知」中可单独设置每日提醒。要让应用按计划尝试提交，请在读取今日状态和开放时段之后，另行开启「定时打卡」，选择时段内的北京时间，允许系统通知并确认。两个开关默认均关闭。
3. 到点时保持应用在前台，或在设定时间后的 15 分钟内点通知解锁打开。系统快捷指令也可选择「按计划核对打卡」或「同步课表」。系统可能要求解锁。[iOS 后台执行受系统调度](https://developer.apple.com/documentation/backgroundtasks/choosing-background-strategies-for-your-app)，本版不在锁屏后台执行学校网页。未打开应用时只会有计划通知，错过时间不会补交。
4. 每天最多自动尝试一次。页面会重新核对学校时段和当天待打卡记录，只有学校回显确认才报告成功。已打卡、免打卡、请假、登录失效、定位失败等状态会分别提示。若提交后中断或结果不明，请在学校页面核实。没有收到提醒时，请检查系统通知及专注模式。

## 常见问题

| 现象 | 检查步骤 |
| --- | --- |
| 只能看到示例 | 先点「退出示例」，再手动加课或登录学校。示例不会覆盖真实课表。 |
| 查不到学校课表 | 确认教务个人中心选中了对应学期，网页已显示个人课表和周次。若登录状态失效，从「同步」重新登录。 |
| 教室显示待确认 | 有些课程的详情需要等待学校页面加载。在周课表选中相应周次，回到同步页更新该周。 |
| 课表有变化但桌面没变 | 首先确认是完整版。打开「桌面」查看共享组提示，手动请求刷新后等待系统更新。如之前换过签名，重新核对主应用和扩展的共享组。 |
| 可以看到计划通知，但没有结果通知 | 如果没有在 15 分钟内打开到前台，提交不会执行。先在「打卡」查看上次执行结果，最终状态以学校记录为准。 |
| 要更换学校账号 | 单独退出登录会保留原课表及绑定标记。换号前先导出日历，确认保存后再清除本机数据。 |

## 数据保存在何处

- 会话由系统 WebKit 管理，登录页不运行课表或打卡识别脚本。应用不保存学校密码，不需要电脑端或独立中转服务器。
- 课表和上次备份使用 AES-GCM 加密，密钥由本机钥匙串管理。账号匹配使用带密钥的摘要。打卡状态摘要、执行结果、提醒和时间偏好保存在机内。清除数据后当天防重复提交标记仍会生效。
- 完整版只向共享容器写入组件显示所需的课程数据，剔除教师和账号标记。该文件受 iOS 文件保护，不含学校会话。主屏幕和导出的日历都可能显示课程或位置，日历还包含教师姓名。请根据需要管理这些内容。
- 应用无第三方统计 SDK。仅在学校网页需要时由系统询问定位许可。代码不生成定位信息。校方页面、登录及定位服务的处理以相应服务方为准。

## 构建与验证

[1.3.0 构建记录](https://github.com/shizhenio/ZoneNaN-kebiao/actions/runs/49981140273)使用 Xcode 26.6 和 iPhone 17 模拟器（iOS 26.5）。9,128 项 Swift 离线断言、18 项课表网页检查和 89 项打卡网页检查均通过。两组界面测试实际执行了加课、标记停课、重启后恢复课程、翻周和检查默认打卡设置。模拟器也验证了钥匙串、加密备份、共享容器读写和六个提醒时间。

在安装 Xcode 及 iPhone 模拟器运行时的 Mac 上，从项目根目录执行以下命令。可在 [Actions](https://github.com/shizhenio/ZoneNaN-kebiao/actions/workflows/ios.yml) 中手动运行同一流程。

```bash
bash ios/Scripts/build.sh
python3 ios/Scripts/verify.py build/ios
```

脚本创建临时模拟器，结束后清理该测试设备。产物在 `build/ios` 中，包括两个未签名的 arm64 包、SHA-256、模拟器截图及验证记录。纯 Swift 逻辑还可以在安装 Swift 的 Linux 或 Mac 上独立测试。

```bash
swiftc ios/Core/*.swift ios/Tests/main.swift -o /tmp/zonenan-tests
/tmp/zonenan-tests
```

测试使用虚构的课表和本地网页。模拟器截图通过 Debug 环境变量选择示例页面。测试没有使用真实学号、密码或打卡记录，尚未验证真实学校登录、位置核验、真机签名、锁屏通知和桌面组件实际刷新。
