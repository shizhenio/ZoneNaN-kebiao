import Foundation

var count = 0
func check(_ value: @autoclosure () -> Bool, _ message: String, line: Int = #line) {
    guard value() else { fatalError("Failed near line \(line): \(message)") }
    count += 1
}

func rejects(_ expected: CampusError, _ body: () throws -> Void) {
    do {
        try body()
        fatalError("Expected rejection")
    } catch let e as CampusError {
        check(expected == e, "wrong error")
    } catch { fatalError("Unexpected error") }
}

let today = Campus.dateID("2026-12-17")!
let now = Campus.date(today, minute: 21 * 60)
let dateID = Campus.iso(now)
let demo = Sample.timetable()
check(demo.valid && demo.personal.count == 308, "synthetic semester")
check(Campus.week(today) == 15 && Campus.weekday(today) == 4, "campus calendar")
check(Campus.week(Campus.plus(-1, Campus.first)) == 0, "boundary before term")
check(Campus.week(Campus.day(week: 22, weekday: 7)) == 22, "last Sunday")
check(!Campus.inTerm(Campus.day(week: 23)), "end of term")
check(Campus.targetWeeks(.all, now: today).count == 22, "all weeks")
check(Campus.targetWeeks(.near, now: Campus.day(week: 22)) == [22], "no extra week")
check(Campus.targetWeeks(.week(0), now: today).isEmpty, "no week zero")
check(Campus.dateID("2026-02-30") == nil && Campus.dateID("2026-01-99") == nil, "bad dates")
for week in 1...22 {
    for day in 1...7 {
        let d = Campus.day(week: week, weekday: day)
        check(Campus.week(d) == week && Campus.weekday(d) == day && Campus.monday(d) == Campus.day(week: week), "navigation")
        check(Campus.dateID(Campus.iso(d)) == d, "stable dates")
    }
}

let tag = String(repeating: "a", count: 64)
let other = String(repeating: "b", count: 64)
let initial = (1...22).map { w in WeekUpdate(index: w, courses: demo.personal.filter { $0.week == w }) }
let first = try MergeResult.merge(initial, requested: Array(1...22), tag: tag, into: Schedule(), now: now)
check(first.plan.valid && first.plan.linked && first.added == 308, "first save")
let encoded = try JSONEncoder().encode(first.plan)
let decoded = try JSONDecoder().decode(Schedule.self, from: encoded)
check(decoded == first.plan, "persistence")
var prior = decoded
let row = prior.on(today)[0]
prior.stopped.insert(row.id)
check(prior.next(today)?.startMinute == 840, "skip stopped course")
check(prior.next(today, official: true)?.startMinute == 600, "official unaffected")
let local = Course(week: 15, day: 4, block: 4, name: "测试,一;二")
prior = try prior.adding([local])
rejects(.duplicate) { _ = try prior.adding([local]) }
var incoming = initial[14]
let room = incoming.courses[0].room
incoming.courses[0].confirmed = false
incoming.courses[0].room = ""
let updated = try MergeResult.merge([incoming], requested: [15], tag: tag, into: prior, now: now)
check(updated.plan.school.first { $0.id == incoming.courses[0].id }?.room == room, "retain previously verified room")
check(updated.plan.school.count == 308 && updated.plan.stopped.contains(row.id) && updated.plan.personal == [local], "merge")
let empty = WeekUpdate(index: 15, courses: [])
let reduced = try MergeResult.merge([empty], requested: [15], tag: tag, into: prior, now: now)
check(reduced.review == [15] && reduced.removed == 14, "review change")
rejects(.mismatch) { _ = try MergeResult.merge([incoming], requested: [15], tag: other, into: prior, now: now) }
rejects(.invalid) { _ = try MergeResult.merge([incoming], requested: [15,16], tag: tag, into: prior, now: now) }
rejects(.invalid) { _ = try MergeResult.merge([incoming,incoming], requested: [15,15], tag: tag, into: prior, now: now) }
rejects(.empty) { _ = try MergeResult.merge([empty], requested: [15], tag: tag, into: Schedule(), now: now) }
var unsafe = incoming
unsafe.courses.append(Course(week: 15, day: 0, block: 9, name: "Bad"))
rejects(.invalid) { _ = try MergeResult.merge([unsafe], requested: [15], tag: tag, into: prior, now: now) }

let snapshot = WidgetSnapshot(plan: prior, official: false, now: today)
let snapshotString = String(decoding: try JSONEncoder().encode(snapshot), as: UTF8.self)
check(!snapshotString.contains(tag) && !snapshotString.contains("示例教师"), "minimal widget data")
let times = WidgetSnapshot.refreshDates(snapshot.courses, now: today)
check(times == Array(Set(times)).sorted() && times.first == today && times.contains(Campus.plus(1,today)), "timeline")
check(!times.contains(row.start) && times.contains(local.end), "widget skips cancelled")
var longName = local
let event = String(decoding: CalendarExport.render([longName, row], now: now), as: UTF8.self)
check(event.contains("DTSTART:20261217T020000Z") && event.contains("DTEND:20261217T034000Z"), "UTC calendar times")
check(event.contains("测试\\,一\\;二") && event.hasSuffix("END:VCALENDAR\r\n"), "ICS escaping")
longName.room = String(repeating: "教室", count: 70)
let wrapped = String(decoding: CalendarExport.render([longName], now: now), as: UTF8.self)
check(wrapped.components(separatedBy: "\r\n").allSatisfy { $0.utf8.count <= 75 }, "UTF8 folding")

check(SchoolSite.isSchedule(SchoolSite.academicURL), "academic route")
check(SchoolSite.isCheckIn(SchoolSite.checkIn), "check-in route")
check(SchoolSite.allows(SchoolSite.entry, forCalendar: false), "authenticated entry")
check(!SchoolSite.allows(SchoolSite.entry, forCalendar: true), "separate hosts")
for url in ["https://ca.csu.edu.cn.evil.test", "http://zhxg.csu.edu.cn", "file:///private/example",
            "https://a@ca.csu.edu.cn", "https://zhxg.csu.edu.cn:8443/", "https://ca.csu.edu.cn@bad.test", "data:text/plain,hi"] {
    check(SchoolSite.host(URL(string: url)) == nil, "origin policy")
}
check(!SchoolSite.isCheckIn(URL(string: "https://zhxg.csu.edu.cn/znzhxgpt_h5/#/other")), "wrong route")

let hours = "20:00-23:30"
for minute in 0..<1440 {
    let time = Campus.date(today, minute: minute)
    check(Campus.parseClock(Campus.clock(minute)) == minute, "minute parsing")
    check(DutyFlow.hours(hours)?.contains(minute) == (minute >= 1200 && minute < 1410), "bounds")
    check(DutyFlow.due(at: time, planned: minute, sentDay: ""), "schedule")
    check(!DutyFlow.due(at: time, planned: minute, sentDay: dateID), "same day")
    check(!DutyFlow.due(at: time.addingTimeInterval(-1), planned: minute, sentDay: ""), "never early")
    check(!DutyFlow.due(at: time.addingTimeInterval(900), planned: minute, sentDay: ""), "late")
}
for invalid in ["20:00-20:00", "20:7-21:19", "-1:12-24:00", "20:00-24:11", "23:00-01:00", "上午"] {
    check(DutyFlow.hours(invalid) == nil, "invalid time range")
}
func duty(_ state: String, ready: Bool = false) -> DutyPage {
    DutyPage(page: "duty", result: state, window: hours, ready: ready)
}
func buildFlow() -> DutyFlow {
    var f = DutyFlow(day: dateID)
    let info = DutyPage(page: "calendar", result: "pending", personal: true, pending: true)
    check(f.consume(duty("pending"), now: now, tick: 0) == nil && f.command == "stats", "check calendar")
    check(f.consume(info, now: now, tick: 1) == nil && f.command == "stats", "first reading")
    check(f.consume(info, now: now, tick: 2) == nil && f.command == "back", "verified pending")
    check(f.consume(duty("pending"), now: now, tick: 3) == nil, "return to page")
    check(f.consume(duty("pending", ready: true), now: now, tick: 4) == nil && f.command == "read", "unstable")
    check(f.consume(duty("pending", ready: true), now: now, tick: 5) == nil && f.command == "submit", "ready")
    check(f.claim(now: now) && !f.claim(now: now), "single attempt")
    return f
}
let clicked = DutyPage(page: "duty", result: "pending", window: hours, clicked: true)
var ok = buildFlow()
check(ok.consume(clicked, now: now, tick: 6) == nil && ok.command == "read", "click is not success")
check(ok.consume(duty("done"), now: now, tick: 7) == .success, "verified success")
var unknown = buildFlow()
check(unknown.consume(duty("pending"), now: now, tick: 6) == .uncertain, "unconfirmed click")
var rollover = buildFlow()
check(rollover.consume(clicked, now: Campus.plus(1, today), tick: 6) == .uncertain, "date rolled over")
for (state, target) in [("done", DutyOutcome.already), ("exempt", .exempt), ("leave", .leave),
                        ("confirmed", .confirmed), ("abnormal", .abnormal), ("early", .window)] {
    var flow = DutyFlow(day: dateID)
    check(flow.consume(duty(state), now: now, tick: 0) == target && !flow.claimed, "skip")
}
for (error, outcome) in [("OUTSIDE", DutyOutcome.outside), ("DENIED", .denied), ("LOCATION", .location)] {
    var flow = DutyFlow(day: dateID)
    check(flow.consume(DutyPage(page:"duty",error:error), now:now, tick:1) == outcome, "school rejection")
}
let emptyWidget = Overview(snapshot:nil,date:now)
check(!emptyWidget.available && emptyWidget.currentWeek.isEmpty && emptyWidget.next == nil,"widget without data")
check(emptyWidget.dayLink?.host == "sync","empty widget link")
let live = WidgetSnapshot(plan:demo,official:false,now:now)
let todayOverview = Overview(snapshot:live,date:Campus.date(today,minute:726))
check(todayOverview.next?.block == 2 && todayOverview.today.count == 3,"next class between blocks")
check(todayOverview.visibleToday.count == 3 && todayOverview.nextLabel == "下一节课","medium display")
let inClass = Overview(snapshot:live,date:Campus.date(today,minute:840))
check(inClass.nextLabel == "正在上课","starts immediately")
let afterClass = Overview(snapshot:live,date:Campus.date(today,minute:940))
check(afterClass.next?.block == 3,"at exact end")
let flip = Overview(snapshot:live,date:now,week:16)
check(flip.week == 16 && flip.next?.day == 5 && flip.today.count == 3,"widget switch week")
check(flip.weekLink?.lastPathComponent == Campus.iso(Campus.day(week:16)),"widget link")
check(flip.nextLink?.lastPathComponent == Campus.iso(Campus.plus(1,today)),"tomorrow link")
check(Overview(snapshot:live,date:now,week:0).week == 15,"invalid selection")
check(Overview(snapshot:live,date:Campus.day(week:23)).next == nil,"term finished")
let busy = try demo.adding([Course(week:15,day:4,block:1,name:"实验"),
                            Course(week:15,day:4,block:5,name:"研讨")])
let collision = Overview(snapshot:WidgetSnapshot(plan:busy,official:false,now:now),date:now)
check(collision.today.count == 5 && collision.visibleToday.last?.block == 5,"dense schedule")
for w in 1...Campus.weekCount {
    let monday = Campus.day(week:w)
    let data = Overview(snapshot:live,date:monday)
    let sunday = Overview(snapshot:live,date:Campus.plus(6,monday))
    check(sunday.tomorrow.count == (w == Campus.weekCount ? 0 : 2),"Sunday to Monday course list")
    check(sunday.tomorrowLink?.lastPathComponent == Campus.iso(Campus.plus(7,monday)),"Sunday to Monday URL")
    check(data.currentWeek.count == 14 && data.currentWeek.allSatisfy({$0.week == w}),"widget week")
    check(data.next?.date == monday && data.dayLink?.lastPathComponent == Campus.iso(monday),"widget Monday")
}
print("PASS \(count) offline checks")
