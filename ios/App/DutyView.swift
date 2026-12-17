import SwiftUI

struct DutyView: View {
    @EnvironmentObject private var store: CampusStore
    private func open(_ mode: PortalMode) {
        guard !store.preview else { return }
        store.refreshing = false
        store.panel = .portal(mode)
    }
    var body: some View {
        Screen {
            HStack {
                Text("平安打卡").font(.largeTitle.bold())
                Spacer()
                Button { store.panel = .dutySettings } label: {
                    Image(systemName:"slider.horizontal.3").roundAction("options",label:"时间与通知")
                }.accessibilityIdentifier("duty-settings").disabled(store.demo)
            }
            VStack(alignment:.leading,spacing:11) {
                Label("智慧学工   /   \(Campus.title(store.now))",systemImage:"moon.stars.fill")
                    .font(.caption.weight(.bold))
                Text(store.digest?.state ?? "今日状态待查询")
                    .font(.system(size:25,weight:.bold)).padding(.top,5)
                Text(store.digest?.window.map { "开放时间  " + $0 } ?? "先登录学校，查看开放时间")
                    .font(.subheadline).lineLimit(2).padding(.trailing,50)
                if let when = store.digest?.when {
                    Text("更新于 " + Campus.clock(Campus.minute(when))).font(.caption).opacity(0.84)
                }
                Button { open(.manual) } label: {
                    Label("打开学校打卡页",systemImage:"arrow.up.right.square")
                }.buttonStyle(PrimaryButton(white:true)).padding(.top,19).disabled(store.demo)
            }.foregroundStyle(.white).padding(20).frame(maxWidth:.infinity,alignment:.leading)
                .background(CampusSky(night:true)).clipShape(RoundedRectangle(cornerRadius:24))
            if store.demo {
                Text("示例模式不会登录或提交，请先退出示例。").font(.subheadline).foregroundStyle(.secondary)
            }
            VStack(spacing:10) {
                Button { open(.status) } label: {
                    MenuLine(icon:"arrow.clockwise",text:"查询今日状态",detail:"只查询")
                }
                Divider()
                Button { open(.history) } label: {
                    MenuLine(icon:"calendar",text:"月度统计",detail:store.digest?.days.map { "\($0) 天" } ?? "")
                }
            }.buttonStyle(.plain).card().disabled(store.demo)
            SectionTitle("时间与通知","北京时间")
            VStack(alignment:.leading,spacing:12) {
                Button { store.panel = .dutySettings } label: {
                    MenuLine(icon:"clock.badge.checkmark",text:"定时打卡",
                             detail:store.autoDuty ? Campus.clock(store.autoMinute) : "未开启")
                }
                Divider()
                Button { store.panel = .dutySettings } label: {
                    MenuLine(icon:"bell",text:"每日提醒",
                             detail:store.reminder ? Campus.clock(store.reminderMinute) : "未开启")
                }
                if (store.autoDuty || store.reminder) && !store.notificationAccess {
                    Label("系统通知已关闭，请到 iPhone 设置中允许通知。",systemImage:"bell.slash")
                        .font(.footnote).foregroundStyle(.orange)
                }
            }.buttonStyle(.plain).card().disabled(store.demo)
            if let record = store.lastResult {
                VStack(alignment:.leading,spacing:9) {
                    Text("上次执行  ·  " + Campus.stamp(record.date)).font(.caption).foregroundStyle(.secondary)
                    Text(record.outcome.title).font(.headline)
                    Text(record.outcome.detail).font(.subheadline).foregroundStyle(.secondary)
                }.card()
            }
            Text("锁屏或切到后台时，iOS 可能暂停网页。收到通知后请在 15 分钟内解锁并打开，保持应用在前台直到学校确认。")
                .font(.footnote).foregroundStyle(.secondary).lineSpacing(4)
        }
    }
}

struct DutySettings: View {
    @EnvironmentObject private var store: CampusStore
    @State private var time = Date()
    @State private var reminderTime = Date()
    @State private var automatic = false
    @State private var remind = false
    @State private var initialized = false
    @State private var confirmation = false
    @State private var saving = false
    @State private var note: String?
    @State private var denied = false
    private var minute: Int { Campus.minute(time) }
    private var valid: Bool {
        guard let digest = store.digest, digest.state != nil, let interval = digest.window,
              let range = DutyFlow.hours(interval) else { return false }
        return range.contains(minute)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Toggle("定时打卡",isOn:$automatic).accessibilityIdentifier("duty-auto")
                    if automatic {
                        DatePicker("每天",selection:$time,displayedComponents:.hourAndMinute)
                        LabeledContent("学校开放时间",value:store.digest?.window ?? "还未读取")
                        if !valid && (!store.autoDuty || minute != store.autoMinute) {
                            Text("请先查询今日状态，再选择学校开放时段内的时间。").font(.footnote).foregroundStyle(.orange)
                            Button("查询今日状态") { store.panel = .portal(.status) }
                        }
                    }
                } header: { Text("前台执行  ·  北京时间") } footer: {
                    Text("每天最多尝试一次。到点后，保持前台或在 15 分钟内点通知打开。学校需要有效登录、真实定位和当天待打卡记录。锁屏或切到后台可能中断。执行后会通知结果。")
                }
                Section {
                    Toggle("每日提醒",isOn:$remind).accessibilityIdentifier("duty-reminder")
                    if remind {
                        DatePicker("每天提醒",selection:$reminderTime,displayedComponents:.hourAndMinute)
                    }
                } footer: { Text("这个提醒只打开打卡页。可与定时打卡分开设置。") }
                Section {
                    Button("发送测试通知",systemImage:"bell.badge") {
                        Task {
                            if await ReminderCenter.authorize() {
                                store.notificationAccess = true
                                do {
                                    try await ReminderCenter.send(title:"通知测试",message:"已收到测试通知，没有执行打卡。",identifier:"campus.test")
                                    note = "测试通知已发出。"
                                } catch { note = "未能发出通知，请检查系统设置。" }
                            } else { denied = true }
                        }
                    }
                    if denied || !store.notificationAccess {
                        Button("打开 iPhone 设置") {
                            if let url = URL(string:UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                        }
                    }
                    if denied { Text("请允许通知后再保存。").foregroundStyle(.orange) }
                    if let note { Text(note).font(.footnote) }
                } footer: {
                    Text("也可在系统「快捷指令」中使用「按计划核对打卡」。运行时仍会检查是否已开启、是否到点以及当天的记录。")
                }
            }
            .navigationTitle("时间与通知").navigationBarTitleDisplayMode(.inline)
            .onAppear {
                guard !initialized else { return }
                initialized = true
                time = Campus.date(store.now,minute:store.autoMinute)
                reminderTime = Campus.date(store.now,minute:store.reminderMinute)
                automatic = store.autoDuty; remind = store.reminder
            }
            .toolbar {
                ToolbarItem(placement:.cancellationAction) { Button("取消") { store.panel = nil }.disabled(saving) }
                ToolbarItem(placement:.confirmationAction) {
                    Button("保存") {
                        if automatic && (!store.autoDuty || minute != store.autoMinute) { confirmation = true }
                        else { save() }
                    }.disabled(saving || (automatic && (!store.autoDuty || minute != store.autoMinute) && !valid))
                }
            }
            .interactiveDismissDisabled(saving)
            .alert("每天 \(Campus.clock(minute)) 尝试提交？",isPresented:$confirmation) {
                Button("取消",role:.cancel) {}
                Button("开启计划") { save() }
            } message: {
                Text("应用在前台时，将在当天开放时段内通过学校页面提交本人打卡。请只在本人实际符合学校要求时开启。")
            }
        }
    }
    private func save() {
        saving = true
        Task {
            defer { saving = false }
            do {
                if automatic != store.autoDuty || (automatic && minute != store.autoMinute) {
                    try await store.setDaily(automatic:true,minute:minute,enabled:automatic)
                }
                let second = Campus.minute(reminderTime)
                if remind != store.reminder || (remind && second != store.reminderMinute) {
                    try await store.setDaily(automatic:false,minute:second,enabled:remind)
                }
                store.panel = nil
            } catch ReminderCenter.NoticeError.permission { denied = true }
            catch { note = "请检查授权和学校开放时段后重试。已保存的设置可在打卡页查看。" }
        }
    }
}
