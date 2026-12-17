import Foundation

struct WidgetSnapshot: Codable {
    var writtenAt: Date
    var courses: [Course]
    var available: Bool
    var official: Bool

    init(plan: Schedule, official: Bool, now: Date) {
        self.writtenAt = now
        self.available = plan.hasData
        self.official = official
        self.courses = plan.courses(official: official, includeStopped: false).map {
            var row = $0
            row.teacher = ""
            return row
        }
    }

    static func refreshDates(_ courses: [Course], now: Date) -> [Date] {
        let limit = Campus.plus(4, now)
        var times: Set<Date> = [now]
        for d in 1...4 { times.insert(Campus.plus(d, now)) }
        for row in courses where row.valid && row.end > now && row.start < limit {
            if row.start > now { times.insert(row.start) }
            times.insert(row.end)
        }
        return times.sorted()
    }
}

enum WidgetStorage {
    static var identifier: String? {
        guard let value = Bundle.main.object(forInfoDictionaryKey: "WidgetGroup") as? String,
              value.hasPrefix("group."), !value.contains("$(") else { return nil }
        return value
    }
    #if os(iOS)
    static var folder: URL? {
        #if STANDALONE
        return nil
        #else
        guard let group = identifier else { return nil }
        return FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group)
        #endif
    }
    static var url: URL? { folder?.appendingPathComponent("widget-v1.json") }
    static func save(_ snapshot: WidgetSnapshot) throws {
        guard let url else { throw CampusError.storage }
        guard snapshot.available else {
            if FileManager.default.fileExists(atPath: url.path) {
                try FileManager.default.removeItem(at: url)
            }
            return
        }
        let data = try JSONEncoder().encode(snapshot)
        try data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        var file = url
        var attributes = URLResourceValues()
        attributes.isExcludedFromBackup = true
        try? file.setResourceValues(attributes)
    }
    static func load() -> WidgetSnapshot? {
        guard let url, let bytes = try? Data(contentsOf: url), bytes.count <= 4_000_000,
              let snapshot = try? JSONDecoder().decode(WidgetSnapshot.self, from: bytes),
              snapshot.courses.allSatisfy(\.valid) else { return nil }
        return snapshot
    }
    #endif
}

enum CalendarExport {
    private static func escape(_ text: String) -> String {
        text.replacingOccurrences(of: "\\", with: "\\\\")
            .replacingOccurrences(of: "\n", with: "\\n")
            .replacingOccurrences(of: ",", with: "\\,")
            .replacingOccurrences(of: ";", with: "\\;")
    }

    // RFC 5545 lines are limited by UTF-8 octets, not by the number of characters.
    private static func folded(_ text: String) -> String {
        var result = "", count = 0
        for scalar in text.unicodeScalars {
            let s = String(scalar)
            if count + s.utf8.count > 75 {
                result += "\r\n "
                count = 1
            }
            result += s
            count += s.utf8.count
        }
        return result
    }
    static func render(_ courses: [Course], now: Date) -> Data {
        let clock = DateFormatter()
        clock.calendar = Calendar(identifier: .gregorian)
        clock.locale = Locale(identifier: "en_US_POSIX")
        clock.timeZone = TimeZone(secondsFromGMT: 0)
        clock.dateFormat = "yyyyMMdd'T'HHmmss'Z'"
        var lines = ["BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//ZoneNaN//Campus Calendar//ZH",
                     "CALSCALE:GREGORIAN", "X-WR-CALNAME:ZoneNaN 课表"]
        for item in courses where item.valid {
            let stamp = clock.string(from: item.start)
            let name = Data(item.name.utf8).base64EncodedString()
            lines += ["BEGIN:VEVENT", "UID:\(stamp)-\(name)@zonenan.local",
                      "DTSTAMP:\(clock.string(from: now))", "DTSTART:\(stamp)",
                      "DTEND:\(clock.string(from: item.end))", "SUMMARY:\(escape(item.name))",
                      "LOCATION:\(escape(item.room))", "DESCRIPTION:\(escape(item.teacher))",
                      "END:VEVENT"]
        }
        lines.append("END:VCALENDAR")
        return Data((lines.map(folded).joined(separator: "\r\n") + "\r\n").utf8)
    }
}

enum Sample {
    static func timetable() -> Schedule {
        var plan = Schedule()
        let names = ["高等数学", "大学物理", "程序设计", "大学英语", "电子技术基础", "工程制图", "体育", "设计素描"]
        let rooms = ["A座 302", "科教楼 208", "信息楼 306", "外语楼 305", "B座 108", "设计楼 201", "体育馆", "美术楼 208"]
        let slots = [(1,0,0),(1,2,5),(2,1,3),(2,2,4),(2,3,2),(3,0,1),(3,2,0),
                     (4,1,4),(4,2,2),(4,3,1),(5,0,3),(5,1,6),(5,3,7),(6,1,0)]
        for w in 1...Campus.weekCount {
            for (day, block, idx) in slots {
                plan.personal.append(Course(week: w, day: day, block: block, name: names[idx],
                    room: rooms[idx], teacher: "示例教师", confirmed: true))
            }
        }
        return plan
    }
}
