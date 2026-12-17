import Foundation

enum Campus {
    static let term = "2026-2027-1"
    static let weekCount = 22
    static let zone = TimeZone(identifier: "Asia/Shanghai")!
    static let calendar: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = zone
        c.firstWeekday = 2
        return c
    }()
    static let first = calendar.date(from: DateComponents(year: 2026, month: 9, day: 7))!
    static let names = ["一", "二", "三", "四", "五", "六", "日"]
    static let starts = [480, 600, 840, 960, 1140, 1260]

    static func plus(_ days: Int, _ date: Date) -> Date {
        calendar.date(byAdding: .day, value: days, to: calendar.startOfDay(for: date))!
    }

    static func monday(_ date: Date) -> Date { plus(1 - weekday(date), date) }
    static func weekday(_ date: Date) -> Int { (calendar.component(.weekday, from: date) + 5) % 7 + 1 }
    static func week(_ date: Date) -> Int {
        let distance = calendar.dateComponents([.day], from: first, to: monday(date)).day ?? 0
        return 1 + distance / 7
    }
    static func clampedWeek(_ date: Date) -> Int { min(weekCount, max(1, week(date))) }
    static func inTerm(_ date: Date) -> Bool { (1...weekCount).contains(week(date)) }
    static func day(week: Int, weekday: Int = 1) -> Date { plus(7 * (week - 1) + weekday - 1, first) }
    static func date(_ date: Date, minute: Int) -> Date {
        calendar.startOfDay(for: date).addingTimeInterval(Double(60 * minute))
    }
    static func minute(_ date: Date) -> Int {
        calendar.component(.hour, from: date) * 60 + calendar.component(.minute, from: date)
    }
    static func clock(_ minute: Int) -> String {
        String(format: "%02d:%02d", minute / 60, minute % 60)
    }
    static func parseClock(_ text: String) -> Int? {
        let pieces = text.split(separator: ":", omittingEmptySubsequences: false)
        guard pieces.count == 2, let h = Int(pieces[0]), let m = Int(pieces[1]),
              (0..<24).contains(h), (0..<60).contains(m), clock(h * 60 + m) == text else { return nil }
        return h * 60 + m
    }
    static func iso(_ date: Date) -> String {
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", c.year!, c.month!, c.day!)
    }
    static func dateID(_ value: String) -> Date? {
        let fields = value.split(separator: "-").compactMap { Int($0) }
        guard fields.count == 3, (2000...2100).contains(fields[0]), (1...12).contains(fields[1]),
              (1...31).contains(fields[2]),
              let date = calendar.date(from: DateComponents(year: fields[0], month: fields[1], day: fields[2])),
              iso(date) == value else { return nil }
        return date
    }
    static func short(_ d: Date) -> String {
        "\(calendar.component(.month, from: d)).\(calendar.component(.day, from: d))"
    }
    static func title(_ d: Date) -> String {
        "\(calendar.component(.month, from: d))月\(calendar.component(.day, from: d))日  周\(names[weekday(d)-1])"
    }
    static func stamp(_ d: Date) -> String { "\(short(d))  \(clock(minute(d)))" }
    static func relative(_ d: Date, to now: Date) -> String {
        if calendar.isDate(d, inSameDayAs: now) { return "今天" }
        if calendar.isDate(d, inSameDayAs: plus(1, now)) { return "明天" }
        return short(d) + " 周" + names[weekday(d)-1]
    }

    static func targetWeeks(_ scope: SyncScope, now: Date) -> [Int] {
        let week = clampedWeek(now)
        switch scope {
        case .all: return Array(week...weekCount) + Array(1..<week)
        case .near: return Array(week...min(weekCount, week+1))
        case .week(let w): return (1...weekCount).contains(w) ? [w] : []
        }
    }
}

enum SyncScope: Equatable {
    case all, near, week(Int)
}

struct Course: Codable, Hashable, Identifiable {
    let week: Int
    let day: Int
    let block: Int
    let name: String
    var room: String = ""
    var teacher: String = ""
    var confirmed = false
    var id: String { "\(week)/\(day)/\(block)/\(name)" }
    var date: Date { Campus.day(week: week, weekday: day) }
    var startMinute: Int { Campus.starts[block] }
    var start: Date { Campus.date(date, minute: startMinute) }
    var end: Date { start.addingTimeInterval(100 * 60) }
    var time: String { "\(Campus.clock(startMinute)) – \(Campus.clock(startMinute + 100))" }
    var sections: String { "第 \(2 * block + 1)–\(2 * block + 2) 节" }
    var place: String { room.isEmpty ? "教室待确认" : room }
    var tint: Int {
        Int(name.utf8.reduce(UInt32(2166136261)) { ($0 ^ UInt32($1)) &* 16777619 } % 7)
    }
    var valid: Bool {
        (1...Campus.weekCount).contains(week) && (1...7).contains(day) &&
            Campus.starts.indices.contains(block) && !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
            [name, room, teacher].allSatisfy {
                $0.count <= 160 && !$0.contains("://") && $0.rangeOfCharacter(from: .controlCharacters) == nil
            }
    }
    static func earlier(_ a: Course, _ b: Course) -> Bool {
        (a.week, a.day, a.block, a.name) < (b.week, b.day, b.block, b.name)
    }
}

struct Schedule: Codable, Equatable {
    var term = Campus.term
    var accountTag = ""
    var school: [Course] = []
    var personal: [Course] = []
    var stopped: Set<String> = []
    var updated: [Int: Date] = [:]
    var lastSync: Date? { updated.values.max() }
    var linked: Bool { !accountTag.isEmpty }
    var hasData: Bool { linked || !personal.isEmpty }
    var valid: Bool {
        term == Campus.term && (!linked || accountTag.utf8.count == 64) &&
            school.count <= 2200 && personal.count <= 1500 &&
            updated.keys.allSatisfy { (1...Campus.weekCount).contains($0) } &&
            school.allSatisfy(\.valid) && personal.allSatisfy(\.valid) &&
            Set(school.map(\.id) + personal.map(\.id)).count == school.count + personal.count
    }

    func courses(official: Bool = false, includeStopped: Bool = true) -> [Course] {
        if official { return school.sorted(by: Course.earlier) }
        return (school + personal).filter { includeStopped || !stopped.contains($0.id) }.sorted(by: Course.earlier)
    }
    func on(_ date: Date, official: Bool = false) -> [Course] {
        let w = Campus.week(date), day = Campus.weekday(date)
        return courses(official: official).filter { $0.week == w && $0.day == day }
    }
    func next(_ date: Date, official: Bool = false) -> Course? {
        courses(official: official, includeStopped: false).first { $0.end > date }
    }
    func adding(_ values: [Course]) throws -> Schedule {
        guard !values.isEmpty else { throw CampusError.invalid }
        var copy = self
        copy.personal.append(contentsOf: values)
        guard copy.valid else { throw CampusError.duplicate }
        return copy
    }
}

enum CampusError: Error, LocalizedError, Equatable {
    case invalid, duplicate, empty, mismatch, term, missing, navigate, wait, storage, login, cancelled, largeChange
    var errorDescription: String? {
        switch self {
        case .invalid: return "页面内容不完整，已保留现有课表。"
        case .duplicate: return "同一节次已有这门课，请检查课程和周次。"
        case .empty: return "没有读到可用的课程，原课表未改动。"
        case .mismatch: return "账号与本机课表不一致。请使用首次同步时的教务账号。"
        case .term: return "请先在学校个人中心选择 \(Campus.term) 学期。"
        case .missing: return "缺少网页适配文件，请重新安装应用。"
        case .navigate: return "页面超出允许的学校站点，已停止访问。"
        case .wait: return "学校页面未能及时加载，请检查网络后重试。"
        case .storage: return "无法打开本机加密数据。请先解锁手机或恢复上次备份。"
        case .login: return "登录状态已失效，请在学校页面重新认证。"
        case .cancelled: return "本次操作已取消。"
        case .largeChange: return "课表变化较大，请手动同步并核对变动。"
        }
    }
}

struct WeekUpdate: Equatable {
    let index: Int
    var courses: [Course]
}

struct MergeResult {
    var plan: Schedule
    var removed = 0
    var added = 0
    var revised = 0
    var review: [Int] = []
    var delta: String { "新增 \(added) 节，移除 \(removed) 节，更新 \(revised) 节" }

    static func merge(_ inputs: [WeekUpdate], requested: [Int], tag: String, into base: Schedule, now: Date) throws -> MergeResult {
        guard base.valid, tag.utf8.count == 64, !inputs.isEmpty,
              Set(requested).count == requested.count, Set(inputs.map(\.index)) == Set(requested),
              inputs.count == requested.count else { throw CampusError.invalid }
        guard !base.linked || tag == base.accountTag else { throw CampusError.mismatch }
        var result = MergeResult(plan: base)
        result.plan.accountTag = tag
        let original = Dictionary(uniqueKeysWithValues: base.school.map { ($0.id, $0) })
        for week in inputs {
            let rows = week.courses
            guard (1...Campus.weekCount).contains(week.index), rows.count <= 84,
                  rows.allSatisfy({ $0.week == week.index && $0.valid }),
                  Set(rows.map(\.id)).count == rows.count else { throw CampusError.invalid }
            let old = base.school.filter { $0.week == week.index }
            let overlap = Set(old.map(\.id)).intersection(rows.map(\.id)).count
            result.removed += old.count - overlap
            result.added += rows.count - overlap
            if !old.isEmpty && (rows.isEmpty || (old.count >= 3 && overlap * 2 < old.count)) {
                result.review.append(week.index)
            }
            result.plan.school.removeAll { $0.week == week.index }
            for var row in rows {
                if let before = original[row.id] {
                    if !row.confirmed {
                        row.room = before.room
                        row.teacher = before.teacher
                    }
                    if row != before { result.revised += 1 }
                }
                result.plan.school.append(row)
            }
            result.plan.updated[week.index] = now
        }
        guard !result.plan.school.isEmpty else { throw CampusError.empty }
        let ids = Set(result.plan.school.map(\.id))
        result.plan.personal.removeAll { ids.contains($0.id) }
        result.plan.school.sort(by: Course.earlier)
        result.plan.stopped.formIntersection(ids.union(result.plan.personal.map(\.id)))
        guard result.plan.valid else { throw CampusError.invalid }
        return result
    }
}
