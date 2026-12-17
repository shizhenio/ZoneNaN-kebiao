import Foundation

enum SchoolSite {
    static let login = "ca.csu.edu.cn"
    static let timetable = "bkwsfw.csu.edu.cn"
    static let attendance = "zhxg.csu.edu.cn"
    static let academicURL = URL(string: "https://bkwsfw.csu.edu.cn/portal/user-center")!
    static let entry = URL(string: "https://zhxg.csu.edu.cn/fdcwonsun/caslogin_h5.jsp")!
    static let checkIn = URL(string: "https://zhxg.csu.edu.cn/znzhxgpt_h5/#/ywViews/qxjlfx/dk/index")!

    static func host(_ url: URL?) -> String? {
        guard let url, let parts = URLComponents(url: url, resolvingAgainstBaseURL: false),
              parts.scheme?.lowercased() == "https", parts.user == nil, parts.password == nil,
              parts.port == nil || parts.port == 443, let host = parts.host?.lowercased(),
              host == parts.percentEncodedHost?.lowercased(), [login, timetable, attendance].contains(host)
        else { return nil }
        return host
    }
    static func allows(_ url: URL?, forCalendar: Bool) -> Bool {
        guard let h = host(url) else { return false }
        return h == login || h == (forCalendar ? timetable : attendance)
    }
    static func isSchedule(_ url: URL?) -> Bool {
        guard let url, host(url) == timetable else { return false }
        return ["/portal/user-center", "/portal/user-center/"].contains(url.path(percentEncoded: true))
    }
    static func isH5(_ url: URL?) -> Bool {
        guard let url, host(url) == attendance else { return false }
        return ["/znzhxgpt_h5/", "/znzhxgpt_h5/index.html"].contains(url.path(percentEncoded: true))
    }
    static func isCheckIn(_ url: URL?) -> Bool {
        guard isH5(url), let fragment = url?.fragment(percentEncoded: true) else { return false }
        return fragment.split(separator: "?", maxSplits: 1).first == "/ywViews/qxjlfx/dk/index"
    }
}

enum DutyOutcome: String, Codable, CaseIterable {
    case success, already, exempt, leave, confirmed, abnormal, outside, location, denied
    case window, unknown, auth, timeout, interrupted, uncertain, duplicate, disabled, notReady

    var title: String {
        switch self {
        case .success: return "打卡成功"
        case .already: return "今日已打卡"
        case .exempt: return "今日免打卡"
        case .leave: return "今日已请假"
        case .confirmed: return "已有代确认记录"
        case .abnormal: return "记录异常，请核对"
        case .outside: return "打卡失败，位置不在范围内"
        case .location: return "打卡失败，学校未能获取定位"
        case .denied: return "学校提示打卡失败"
        case .window: return "不在学校打卡时段"
        case .unknown: return "未识别到可提交的打卡记录"
        case .auth: return "需要重新登录学校"
        case .timeout: return "打卡页面加载超时"
        case .interrupted: return "打卡已中断"
        case .uncertain: return "打卡结果待核实"
        case .duplicate: return "今天已尝试过自动打卡"
        case .disabled: return "定时打卡已关闭"
        case .notReady: return "打卡条件未满足"
        }
    }

    var detail: String {
        switch self {
        case .success: return "学校页面已确认今天的校内住宿记录。"
        case .already, .exempt, .leave, .confirmed, .abnormal: return "本次已跳过，请以智慧学工的记录为准。"
        case .uncertain, .duplicate: return "不会再次自动提交，请到学校页面核对今天的记录。"
        case .auth: return "先打开打卡页完成学校登录，再查今日状态。"
        case .location, .outside: return "请核对实际地点和定位权限，再到学校页面处理。"
        case .window: return "请核对今日开放时段和设定的北京时间。"
        case .notReady: return "请保持应用在前台，并核对通知授权及计划时间。"
        default: return "请打开学校打卡页核对，必要时手动打卡。"
        }
    }
}

struct DutyPage: Codable, Equatable {
    var page: String
    var result: String?
    var window: String?
    var error: String?
    var days: Int?
    var personal: Bool?
    var pending: Bool?
    var returned: Bool?
    var ready: Bool?
    var clicked: Bool?
    var ack: Bool?
    var switched: Bool?

    var status: String? {
        switch result {
        case "done": return "今日已打卡"
        case "pending": return "今日待打卡"
        case "exempt": return "今日免打卡"
        case "leave": return "今日已请假"
        case "early": return "尚未开始"
        case "closed": return "今日打卡已结束"
        case "confirmed": return "已有代确认记录"
        case "abnormal": return "记录异常"
        default: return nil
        }
    }
}

struct DutyDigest: Codable, Equatable {
    var day: String
    var state: String?
    var window: String?
    var days: Int?
    var when: Date

    mutating func update(_ page: DutyPage, at time: Date) {
        if day != Campus.iso(time) { self = DutyDigest(day: Campus.iso(time), when: time) }
        if let s = page.status { state = s }
        if let interval = page.window, DutyFlow.hours(interval) != nil { window = interval }
        if let n = page.days, (0...31).contains(n) { days = n }
        when = time
    }
}

struct DutyRecord: Codable, Equatable {
    let outcome: DutyOutcome
    let date: Date
}

struct DutyFlow {
    enum Phase { case discover, calendar, back, ready, dispatch, verify, recheck }
    private(set) var phase: Phase = .discover
    private(set) var window = ""
    private(set) var claimed = false
    private(set) var clicked = false
    private var stable = 0
    private var began: TimeInterval?
    let day: String
    init(day: String) { self.day = day }

    static func hours(_ value: String) -> Range<Int>? {
        let pieces = value.split(separator: "-", omittingEmptySubsequences: false)
        guard pieces.count == 2, let a = Campus.parseClock(String(pieces[0])),
              let b = Campus.parseClock(String(pieces[1])), a < b else { return nil }
        return a..<b
    }
    static func due(at time: Date, planned minute: Int, sentDay: String) -> Bool {
        guard (0..<1440).contains(minute), Campus.iso(time) != sentDay else { return false }
        let elapsed = time.timeIntervalSince(Campus.date(time, minute: minute))
        return elapsed >= 0 && elapsed < 15 * 60
    }

    var command: String {
        switch phase {
        case .calendar, .recheck: return "stats"
        case .back: return "back"
        case .dispatch: return "submit"
        default: return "read"
        }
    }
    var timeout: DutyOutcome { claimed ? .uncertain : .timeout }
    private mutating func go(_ next: Phase, _ tick: TimeInterval) {
        phase = next
        began = tick
        stable = 0
    }
    mutating func claim(now: Date) -> Bool {
        guard !claimed, phase == .dispatch, Campus.iso(now) == day,
              Self.hours(window)?.contains(Campus.minute(now)) == true else { return false }
        claimed = true
        return true
    }

    mutating func consume(_ reply: DutyPage, now: Date, tick: TimeInterval) -> DutyOutcome? {
        guard Campus.iso(now) == day else { return claimed ? .uncertain : .window }
        let duty = reply.page == "duty", calendar = reply.page == "calendar"
        guard duty || calendar else { return nil }
        if began == nil { began = tick }
        let elapsed = tick - (began ?? tick)
        if phase == .dispatch {
            guard claimed, reply.clicked == true else { return .uncertain }
            clicked = true
            go(.verify, tick)
            return nil
        }
        if reply.result == "done" && (duty || reply.personal == true) {
            return clicked ? .success : .already
        }
        if !claimed {
            switch reply.result {
            case "exempt": return .exempt
            case "confirmed": return .confirmed
            case "leave": return .leave
            case "abnormal": return .abnormal
            default: break
            }
        }
        switch reply.error {
        case "LOCATION": return .location
        case "OUTSIDE": return .outside
        case "DENIED": return .denied
        default: break
        }
        if phase == .verify {
            if duty && (reply.ack == true || elapsed > 32) { go(.recheck, tick) }
            return nil
        }
        if phase == .recheck { return elapsed > 14 ? .uncertain : nil }
        if duty {
            if reply.result == "early" || reply.result == "closed" { return .window }
            guard let range = reply.window, let hours = Self.hours(range) else { return elapsed > 18 ? .unknown : nil }
            guard hours.contains(Campus.minute(now)) else { return .window }
            guard window.isEmpty || range == window else { return .unknown }
            window = range
        }
        if elapsed > 21 { return .unknown }
        switch phase {
        case .discover:
            if duty && reply.result == "pending" { go(.calendar, tick) }
        case .calendar:
            stable = calendar && reply.personal == true && reply.pending == true && reply.result == "pending" ? stable + 1 : 0
            if stable >= 2 { go(.back, tick) }
        case .back:
            if duty || reply.returned == true { go(.ready, tick) }
        case .ready:
            stable = duty && reply.ready == true && reply.result == "pending" ? stable + 1 : 0
            if stable >= 2 { go(.dispatch, tick) }
        default: break
        }
        return nil
    }
}
