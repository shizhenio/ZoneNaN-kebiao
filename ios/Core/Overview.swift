import Foundation

struct Overview {
    let date: Date
    let week: Int
    let available: Bool
    let official: Bool
    let currentWeek: [Course]
    let today: [Course]
    let tomorrow: [Course]
    let next: Course?

    init(snapshot: WidgetSnapshot?, date: Date, week requested: Int? = nil) {
        let n = requested.flatMap { (1...Campus.weekCount).contains($0) ? $0 : nil } ?? Campus.clampedWeek(date)
        self.date = date
        self.week = n
        self.official = snapshot?.official ?? false
        self.available = snapshot?.available ?? false
        let rows = snapshot?.courses ?? []
        let day = Campus.weekday(date), week = Campus.week(date)
        self.currentWeek = rows.filter { $0.week == n }
        self.today = rows.filter { $0.week == week && $0.day == day }
        let tomorrow = Campus.plus(1,date)
        let nextWeek = Campus.week(tomorrow), nextDay = Campus.weekday(tomorrow)
        self.tomorrow = rows.filter { $0.week == nextWeek && $0.day == nextDay }
        self.next = rows.first { $0.week >= week && $0.end > date }
    }
    static var example: Overview {
        let now = Campus.date(Campus.day(week:15,weekday:4),minute:726)
        return Overview(snapshot:WidgetSnapshot(plan:Sample.timetable(),official:false,now:now),date:now)
    }
    var dayLink: URL? {
        URL(string:available ? "zonenan://day/" + Campus.iso(date) : "zonenan://sync")
    }
    var tomorrowLink: URL? {
        URL(string:available ? "zonenan://day/" + Campus.iso(Campus.plus(1,date)) : "zonenan://sync")
    }
    var nextLink: URL? {
        guard let next else { return dayLink }
        return URL(string:"zonenan://day/" + Campus.iso(next.date))
    }
    var weekLink: URL? {
        URL(string:available ? "zonenan://week/" + Campus.iso(Campus.day(week:week)) : "zonenan://sync")
    }
    var visibleToday: [Course] {
        let active = today.firstIndex { $0.end > date } ?? today.count
        let start = min(max(today.count-3,0),active)
        return Array(today.dropFirst(start).prefix(3))
    }
    var nextLabel: String {
        guard let next else { return available ? "课表" : "ZoneNaN" }
        if next.start <= date { return "正在上课" }
        if Campus.calendar.isDate(next.date,inSameDayAs:date) { return "下一节课" }
        return Campus.relative(next.date,to:date)
    }
}
