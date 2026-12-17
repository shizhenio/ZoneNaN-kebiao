import SwiftUI
import WidgetKit
import WebKit
import UserNotifications

enum Tab: Int, CaseIterable { case agenda, week, checkIn, widgets, sync }

enum PortalMode: Equatable {
    case schedule(SyncScope, silent: Bool)
    case manual, status, history, scheduled
    var academic: Bool { if case .schedule = self { return true }; return false }
    var silent: Bool { if case .schedule(_, true) = self { return true }; return false }
    var title: String {
        switch self {
        case .schedule: return "学校同步"
        case .manual: return "平安打卡"
        case .history: return "月度统计"
        case .status: return "今日状态"
        case .scheduled: return "按计划打卡"
        }
    }
}

enum Panel: Identifiable {
    case portal(PortalMode), course(Course), add, search, chooseWeek, dutySettings, matching([Course])
    var id: String {
        switch self {
        case .portal(let m): return "portal-" + m.title
        case .course(let c): return "course-" + c.id
        case .add: return "add"
        case .search: return "search"
        case .chooseWeek: return "week"
        case .dutySettings: return "duty"
        case .matching: return "matches"
        }
    }
}

@MainActor
final class CampusStore: ObservableObject {
    let vault: CampusVault
    private let defaults: UserDefaults
    @Published var tab = Tab.agenda
    @Published var panel: Panel?
    @Published var selected = Date()
    @Published var now = Date()
    @Published private(set) var stored = Schedule()
    @Published private(set) var readError = false
    @Published private(set) var demo = false
    @Published var notice: String?
    @Published var activity = ""
    @Published var autoSync = false
    @Published var interval = 30
    @Published var official = false
    @Published var autoDuty = false
    @Published var reminder = false
    @Published var autoMinute = 1260
    @Published var reminderMinute = 1260
    @Published var duty: DutyDigest?
    @Published var lastResult: DutyRecord?
    @Published var notificationAccess = false
    @Published var shared = false
    @Published var refreshing = false
    @Published var changing = false
    @Published var isActive = false
    @Published var loggingOut = false
    private var lastSyncTry = Date.distantPast
    private var attemptRunning = false
    private var pendingUntil = Date.distantPast
    private static let example = Sample.timetable()
    var plan: Schedule { demo ? Self.example : stored }
    var digest: DutyDigest? { duty?.day == Campus.iso(now) ? duty : nil }
    var week: Int { Campus.clampedWeek(selected) }
    var officialView: Bool { !demo && official && stored.linked }
    var preview = false
    var clock: Date { preview ? now : Date() }

    init() {
        #if DEBUG && targetEnvironment(simulator)
        let suite = ProcessInfo.processInfo.environment["ZONENAN_UI_SUITE"].flatMap { UUID(uuidString:$0) }
        if let key = suite?.uuidString {
            vault = CampusVault(testRoot:FileManager.default.temporaryDirectory.appendingPathComponent(key))
            defaults = UserDefaults(suiteName:"UITest-" + key) ?? .standard
        } else {
            vault = CampusVault()
            defaults = .standard
        }
        #else
        vault = CampusVault()
        defaults = .standard
        #endif
        #if DEBUG && targetEnvironment(simulator)
        if suite != nil {
            selected = Campus.day(week:15,weekday:4)
        }
        if ProcessInfo.processInfo.environment["ZONENAN_SELFTEST"] == "1" { preview = true; return }
        if let view = ProcessInfo.processInfo.environment["ZONENAN_PREVIEW"] {
            preview = true
            demo = ["day", "week", "widgets"].contains(view)
            now = Campus.date(Campus.day(week: 15, weekday: 4), minute: 726)
            selected = now
            tab = ["week": Tab.week, "duty": .checkIn, "widgets": .widgets, "sync": .sync][view] ?? .agenda
            return
        }
        #endif
        do { stored = try vault.load() } catch { readError = true }
        autoSync = defaults.bool(forKey: "sync") && stored.linked
        interval = [15,30,60,120].contains(defaults.integer(forKey: "interval")) ? defaults.integer(forKey: "interval") : 30
        official = defaults.bool(forKey: "official") && stored.linked
        autoDuty = defaults.bool(forKey: "autoDuty")
        reminder = defaults.bool(forKey: "reminder")
        if let n = defaults.object(forKey: "autoMinute") as? Int, (0..<1440).contains(n) { autoMinute = n }
        if let n = defaults.object(forKey: "reminderMinute") as? Int, (0..<1440).contains(n) { reminderMinute = n }
        if let data = defaults.data(forKey: "duty") { duty = try? JSONDecoder().decode(DutyDigest.self, from: data) }
        if let data = defaults.data(forKey: "result") { lastResult = try? JSONDecoder().decode(DutyRecord.self, from: data) }
        if let time = defaults.object(forKey: "lastTry") as? Date { lastSyncTry = time }
        if !readError { publishWidgets() }
        if defaults.bool(forKey: "startedAttempt") {
            defaults.set(false, forKey: "startedAttempt")
            report(.uncertain)
        }
    }

    func publishWidgets() {
        #if DEBUG && targetEnvironment(simulator)
        if ProcessInfo.processInfo.environment["ZONENAN_UI_SUITE"] != nil { return }
        #endif
        guard !preview else { return }
        do {
            try WidgetStorage.save(WidgetSnapshot(plan: stored, official: officialView, now: Date()))
            shared = true
            WidgetCenter.shared.reloadAllTimelines()
        } catch { shared = false }
    }
    func switchView(_ value: Bool) {
        guard !demo && stored.linked else { return }
        official = value
        defaults.set(value, forKey: "official")
        publishWidgets()
    }
    func sample(_ on: Bool) {
        guard !preview else { return }
        demo = on
        selected = on && !Campus.inTerm(now) ? Campus.day(week: 1) : now
        tab = .agenda
    }
    func setAutoSync(_ enabled: Bool) {
        autoSync = enabled && stored.linked
        defaults.set(autoSync, forKey: "sync")
        if !autoSync { refreshing = false }
    }
    func setInterval(_ value: Int) {
        interval = value
        defaults.set(value, forKey: "interval")
    }
    func beginSync(_ scope: SyncScope) {
        guard !readError, !loggingOut else { return }
        demo = false
        refreshing = false
        panel = .portal(.schedule(stored.linked ? scope : .all, silent: false))
    }
    func save(_ plan: Schedule) throws {
        guard !demo, !readError else { throw CampusError.storage }
        try vault.save(plan)
        stored = plan
        publishWidgets()
    }
    func commit(_ result: MergeResult, original: Schedule) throws {
        guard stored == original, !loggingOut else { throw CampusError.largeChange }
        try save(result.plan)
        activity = "已同步  ·  \(result.delta)"
        markSync()
        if !original.linked { selected = now }
    }
    func markSync() {
        lastSyncTry = Date()
        defaults.set(lastSyncTry, forKey: "lastTry")
    }
    func restore() {
        do {
            stored = try vault.restore()
            demo = false
            readError = false
            setAutoSync(false)
            switchView(false)
            publishWidgets()
            activity = "已恢复上一份课表，自动检查已暂停。"
        } catch { notice = "无法恢复，请确认手机已解锁。" }
    }
    func appear() async {
        isActive = true
        guard !preview else { return }
        if readError, let existing = try? vault.load() {
            stored = existing; readError = false; publishWidgets()
        }
        notificationAccess = await ReminderCenter.allowed()
        guard isActive else { return }
        if EntryRouter.shared.request == nil { tick(reopening: true) }
    }
    func tick(reopening: Bool = false) {
        guard !preview, isActive else { return }
        let current = Date()
        if Campus.iso(current) != Campus.iso(now), Campus.iso(selected) == Campus.iso(now) { selected = current }
        now = current
        guard !demo, panel == nil, !loggingOut, !changing else { return }
        if checkSchedule(at: current) { return }
        guard !refreshing, !attemptRunning, !readError, autoSync, stored.linked,
              Campus.inTerm(current), current.timeIntervalSince(lastSyncTry) >= Double(reopening ? 300 : interval * 60)
        else { return }
        markSync()
        activity = "正在核对本周和下周…"
        refreshing = true
    }
    func enter(_ destination: EntryRouter.Destination) {
        guard !loggingOut, !preview else { return }
        if panel != nil { return }
        demo = false
        refreshing = false
        switch destination {
        case .checkIn: tab = .checkIn
        case .sync: tab = .sync; beginSync(.near)
        case .attempt:
            tab = .checkIn
            guard autoDuty else { notice = "定时打卡未开启，请先检查设置。"; return }
            if !checkSchedule(at: Date()), !attemptRunning { notice = "当前不在执行时间内，或今天已尝试过。请查看今日记录。" }
        }
    }

    func update(_ info: DutyPage) {
        guard !preview, !loggingOut else { return }
        let current = Date()
        var d = duty ?? DutyDigest(day: Campus.iso(current), when: current)
        d.update(info, at: current)
        if d.state == nil && d.window == nil && d.days == nil { return }
        if let old = duty, old.day == d.day, old.state == d.state && old.days == d.days && old.window == d.window,
           current.timeIntervalSince(old.when) < 10 { return }
        duty = d
        defaults.set(try? JSONEncoder().encode(d), forKey: "duty")
    }
    func setDaily(automatic: Bool, minute: Int, enabled: Bool) async throws {
        guard !preview, !changing, !loggingOut else { throw CampusError.cancelled }
        changing = true
        defer { changing = false }
        if automatic && enabled {
            guard let digest, digest.state != nil, let s = digest.window, let range = DutyFlow.hours(s),
                  range.contains(minute) else { throw CampusError.invalid }
        }
        try await ReminderCenter.setDaily(automatic: automatic, minute: minute, enabled: enabled)
        if automatic {
            autoDuty = enabled; autoMinute = minute
        } else {
            reminder = enabled; reminderMinute = minute
        }
        defaults.set(enabled, forKey: automatic ? "autoDuty" : "reminder")
        defaults.set(minute, forKey: automatic ? "autoMinute" : "reminderMinute")
        notificationAccess = await ReminderCenter.allowed()
    }

    // All entry points share this gate. Only the foreground web view can initiate a submission.
    @discardableResult private func checkSchedule(at date: Date) -> Bool {
        guard isActive, autoDuty, !preview, !demo, !attemptRunning, !loggingOut, !changing, panel == nil,
              DutyFlow.due(at: date, planned: autoMinute, sentDay: defaults.string(forKey: "attemptDay") ?? "")
        else { return false }
        attemptRunning = true
        refreshing = false
        defaults.set(Campus.iso(date), forKey: "attemptDay")
        defaults.set(true, forKey: "startedAttempt")
        pendingUntil = Campus.date(date, minute: autoMinute).addingTimeInterval(15 * 60)
        if !notificationAccess { report(.notReady); return true }
        do {
            if try vault.lastAttempt() == Campus.iso(date) { report(.duplicate); return true }
        } catch { report(.notReady); return true }
        tab = .checkIn
        panel = .portal(.scheduled)
        return true
    }
    func maySubmit(_ day: String) -> Bool {
        let date = Date()
        return isActive && attemptRunning && !preview && !demo && autoDuty && !loggingOut && notificationAccess &&
            day == Campus.iso(date) && date < pendingUntil && date >= Campus.date(date, minute: autoMinute)
    }
    func finish(_ outcome: DutyOutcome) {
        guard attemptRunning else { return }
        report(outcome)
    }
    private func report(_ outcome: DutyOutcome) {
        attemptRunning = false
        defaults.set(false, forKey: "startedAttempt")
        let record = DutyRecord(outcome: outcome, date: Date())
        lastResult = record
        defaults.set(try? JSONEncoder().encode(record), forKey: "result")
        guard !preview else { return }
        Task {
            try? await ReminderCenter.send(title: outcome.title, message: outcome.detail, identifier: "campus.result")
        }
    }
    func clear(reset: Bool) async {
        guard !preview, !loggingOut, !changing else { return }
        loggingOut = true
        defer { loggingOut = false }
        refreshing = false
        setAutoSync(false)
        autoDuty = false
        defaults.set(false, forKey: "autoDuty")
        let ids = reset ? [ReminderCenter.scheduleID, ReminderCenter.reminderID] : [ReminderCenter.scheduleID]
        ReminderCenter.center.removePendingNotificationRequests(withIdentifiers: ids)
        ReminderCenter.center.removeAllDeliveredNotifications()
        duty = nil; lastResult = nil; demo = false
        defaults.removeObject(forKey: "duty"); defaults.removeObject(forKey: "result")
        await WKWebsiteDataStore.default().removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince: .distantPast)
        if reset {
            do {
                try vault.eraseCalendar()
                readError = false; stored = Schedule(); official = false; reminder = false
                defaults.set(false, forKey: "reminder"); defaults.set(false, forKey: "official")
                publishWidgets()
                selected = now; tab = .agenda
            } catch { notice = "无法清除课表，请先解锁手机再试。" }
        }
        activity = reset ? "已清除本机日程及会话" : "已退出学校账号，课表已保留。"
    }
}
