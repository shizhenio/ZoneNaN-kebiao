import WidgetKit
import SwiftUI
import AppIntents

private let weekKind = "ZoneNaNWeek"
private let todayKind = "ZoneNaNToday"

private enum WeekChoice {
    static var settings: UserDefaults? {
        guard WidgetStorage.folder != nil, let group = WidgetStorage.identifier else { return nil }
        return UserDefaults(suiteName:group)
    }
    static func tomorrow(at date: Date) -> Bool {
        settings?.string(forKey:"showTomorrowOn") == Campus.iso(date)
    }
    static func current(at date: Date) -> Int {
        let anchor = Campus.iso(Campus.monday(date))
        guard let store = settings, store.string(forKey:"anchor") == anchor,
              (1...Campus.weekCount).contains(store.integer(forKey:"selected")) else { return Campus.clampedWeek(date) }
        return store.integer(forKey:"selected")
    }
}

struct ToggleTomorrow: AppIntent {
    static var title: LocalizedStringResource = "切换今天和明天"
    static var isDiscoverable: Bool = false
    static var openAppWhenRun: Bool = false

    func perform() async throws -> some IntentResult {
        let now = Date()
        if let settings = WeekChoice.settings {
            let value = WeekChoice.tomorrow(at:now) ? "" : Campus.iso(now)
            settings.set(value,forKey:"showTomorrowOn")
            WidgetCenter.shared.reloadTimelines(ofKind:todayKind)
        }
        return .result()
    }
}

struct TurnWeek: AppIntent {
    static var title: LocalizedStringResource = "切换教学周"
    static var isDiscoverable: Bool = false
    static var openAppWhenRun: Bool = false
    @Parameter(title:"方向") var distance: Int
    init() {}
    init(_ value: Int) { self.distance = value }
    func perform() async throws -> some IntentResult {
        let now = Date()
        let start = WeekChoice.current(at:now)
        let target = distance == 0 ? Campus.clampedWeek(now) : start + (distance < 0 ? -1 : 1)
        if (1...Campus.weekCount).contains(target), let settings = WeekChoice.settings {
            settings.set(Campus.iso(Campus.monday(now)),forKey:"anchor")
            settings.set(target,forKey:"selected")
            WidgetCenter.shared.reloadTimelines(ofKind:weekKind)
        }
        return .result()
    }
}

private struct Row: TimelineEntry {
    let data: Overview
    var date: Date { data.date }
    var tomorrow = false
}
private struct ScheduleProvider: TimelineProvider {
    func placeholder(in context: Context) -> Row { Row(data:.example) }
    func getSnapshot(in context: Context, completion: @escaping (Row) -> Void) {
        let now = Date()
        let snapshot = WidgetStorage.load()
        let data = Overview(snapshot:snapshot,date:now,week:WeekChoice.current(at:now))
        completion(Row(data:context.isPreview && !data.available ? .example : data))
    }
    func getTimeline(in context: Context, completion: @escaping (Timeline<Row>) -> Void) {
        let now = Date()
        let snapshot = WidgetStorage.load()
        let dates = WidgetSnapshot.refreshDates(snapshot?.courses ?? [],now:now)
        let entries = dates.map { time in
            Row(data:Overview(snapshot:snapshot,date:time,week:WeekChoice.current(at:time)),tomorrow:WeekChoice.tomorrow(at:time))
        }
        completion(Timeline(entries:entries,policy:.after(Campus.plus(1,now))))
    }
}

private struct WeekButtons: View {
    let week: Int
    var body: some View {
        HStack(spacing:3) {
            if week > 1 {
                Button(intent:TurnWeek(-1)) { Image(systemName:"chevron.left").frame(width:28,height:28) }
                    .accessibilityLabel("上一周")
            }
            Button(intent:TurnWeek(0)) { Text("本周").frame(height:28) }
            if week < Campus.weekCount {
                Button(intent:TurnWeek(1)) { Image(systemName:"chevron.right").frame(width:28,height:28) }
                    .accessibilityLabel("下一周")
            }
        }.font(.system(size:12,weight:.bold)).buttonStyle(.plain).foregroundStyle(Color.campusBlue)
    }
}

private struct NextClass: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind:"ZoneNaNNext",provider:ScheduleProvider()) { entry in
            NextTile(data:entry.data).privacySensitive()
                .containerBackground(for:.widget) { NextBackdrop() }
                .widgetURL(entry.data.nextLink)
        }
        .configurationDisplayName("下一节课")
        .description("查看上课时间和教室，轻点打开当天日程。")
        .supportedFamilies([.systemSmall])
        .contentMarginsDisabled()
        .containerBackgroundRemovable(false)
    }
}
private struct TodayClasses: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind:todayKind,provider:ScheduleProvider()) { entry in
            let control = Button(intent:ToggleTomorrow()) {
                Image(systemName:entry.tomorrow ? "chevron.backward" : "chevron.forward")
                    .font(.caption.bold()).frame(width:28,height:24)
                    .background(Color.campusBlue.opacity(0.10),in:Capsule())
            }.buttonStyle(.plain).foregroundStyle(Color.campusBlue)
                .accessibilityLabel(entry.tomorrow ? "查看今天" : "查看明天")
            TodayTile(data:entry.data,showTomorrow:entry.tomorrow,changeDay:AnyView(control)).privacySensitive()
                .containerBackground(for:.widget) { Color(uiColor:.systemBackground) }
                .widgetURL(entry.tomorrow ? entry.data.tomorrowLink : entry.data.dayLink)
        }
        .configurationDisplayName("今日课表")
        .description("随上课进度展示当天课程，点箭头切换明天。")
        .supportedFamilies([.systemMedium])
        .contentMarginsDisabled()
    }
}
private struct WeekClasses: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind:weekKind,provider:ScheduleProvider()) { entry in
            WeekTile(data:entry.data) { WeekButtons(week:entry.data.week) }
                .privacySensitive()
                .containerBackground(for:.widget) { Color(uiColor:.systemBackground) }
                .widgetURL(entry.data.weekLink)
        }
        .configurationDisplayName("整周课表")
        .description("左右切换周次，点本周返回。")
        .supportedFamilies([.systemLarge])
        .contentMarginsDisabled()
    }
}

@main
struct ZoneWidgets: WidgetBundle {
    var body: some Widget {
        NextClass()
        TodayClasses()
        WeekClasses()
    }
}
