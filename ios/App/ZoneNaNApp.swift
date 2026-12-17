import SwiftUI
import Combine
import WebKit

@main
struct ZoneNaNApp: App {
    @UIApplicationDelegateAdaptor(NotificationDelegate.self) private var delegate
    @StateObject private var store = CampusStore()
    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(store)
                .environment(\.locale, Locale(identifier:"zh_CN"))
                .environment(\.timeZone, Campus.zone)
                .environment(\.calendar, Campus.calendar)
                .tint(.campusBlue)
        }
    }
}

struct RootView: View {
    @EnvironmentObject private var store: CampusStore
    @Environment(\.scenePhase) private var phase
    @ObservedObject private var router = EntryRouter.shared
    private let timer = Timer.publish(every: 12, on: .main, in: .common).autoconnect()

    var body: some View {
        ZStack {
            if store.refreshing {
                SyncHost(store: store)
                    .allowsHitTesting(false).accessibilityHidden(true)
            }
            TabView(selection: $store.tab) {
                AgendaView().tabItem { Label("日程",systemImage:"calendar") }.tag(Tab.agenda)
                WeekView().tabItem { Label("周课表",systemImage:"tablecells") }.tag(Tab.week)
                DutyView().tabItem { Label("打卡",systemImage:"checkmark.circle") }.tag(Tab.checkIn)
                WidgetsView().tabItem { Label("桌面",systemImage:"square.grid.2x2") }.tag(Tab.widgets)
                SyncView().tabItem { Label("同步",systemImage:"arrow.triangle.2.circlepath") }.tag(Tab.sync)
            }
            .background(Color.canvas)
            .disabled(store.loggingOut)
            if store.loggingOut { ProgressView("清理登录状态…").padding().background(.regularMaterial, in: Capsule()) }
        }
        .sheet(item: $store.panel) { panel in
            switch panel {
            case .portal(let mode): PortalView(store:store, mode:mode)
            case .course(let row): CourseDetails(row:row)
            case .add: AddCourseView()
            case .search: CourseSearch()
            case .chooseWeek: WeekPicker()
            case .dutySettings: DutySettings()
            case .matching(let rows): ConflictsView(rows:rows)
            }
        }
        .alert("ZoneNaN 课表", isPresented: Binding(get:{store.notice != nil},set:{if !$0 {store.notice = nil}})) {
            Button("知道了",role:.cancel) {}
        } message: { Text(store.notice ?? "") }
        .task {
            #if DEBUG && targetEnvironment(simulator)
            if ProcessInfo.processInfo.environment["ZONENAN_SELFTEST"] == "1" {
                await SimulatorChecks.run()
                return
            }
            #endif
            if phase == .active { await store.appear(); route() }
        }
        .onChange(of: phase) { _, value in
            store.isActive = value == .active
            if value == .active { Task { await store.appear(); route() } }
            if value == .background { store.refreshing = false }
        }
        .onReceive(timer) { _ in store.tick() }
        .onChange(of: router.request) { _, _ in route() }
        .onChange(of: store.panel?.id) { _, id in if id == nil { route() } }
        .onOpenURL { url in
            #if STANDALONE
            let expected = "zonenan-standalone"
            #else
            let expected = "zonenan"
            #endif
            guard url.scheme == expected, !store.loggingOut else { return }
            if url.host == "day" || url.host == "week" {
                let day = Campus.dateID(url.lastPathComponent) ?? Date()
                store.selected = day
                store.tab = url.host == "day" ? .agenda : .week
            } else if url.host == "sync" { store.tab = .sync }
            else if url.host == "checkin" { store.tab = .checkIn }
        }
    }
    private func route() {
        guard store.isActive, let destination = router.request else { return }
        // A foreground timer and the tap on its notification may arrive together.
        if case .attempt = destination, case .portal(.scheduled)? = store.panel {
            router.request = nil
            return
        }
        guard store.panel == nil else { return }
        router.request = nil
        store.enter(destination)
    }
}

struct SyncHost: View {
    @StateObject private var driver: PortalDriver
    init(store: CampusStore) {
        _driver = StateObject(wrappedValue: PortalDriver(mode:.schedule(.near, silent:true), store:store))
    }
    var body: some View {
        WebSurface(browser:driver.browser)
            .task { await driver.start() }
            .onDisappear { driver.cancel() }
    }
}

struct PortalView: View {
    @StateObject private var driver: PortalDriver
    @State private var attempt = 0
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scene
    init(store: CampusStore, mode: PortalMode) {
        _driver = StateObject(wrappedValue: PortalDriver(mode:mode, store:store))
    }

    var body: some View {
        NavigationStack {
            VStack(alignment:.leading,spacing:0) {
                VStack(alignment:.leading, spacing:8) {
                    Label(driver.domain.isEmpty ? "中南大学" : driver.domain, systemImage:"lock.fill")
                        .font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                    Text(driver.progress).font(.subheadline.weight(.medium))
                    if let fraction = driver.fraction { ProgressView(value:fraction) }
                }.padding().frame(maxWidth:.infinity,alignment:.leading).background(Color.canvas)
                Divider()
                if let issue = driver.issue {
                    Spacer()
                    ContentUnavailableView("暂时无法完成", systemImage:"wifi.exclamationmark", description:Text(issue))
                    if driver.mode != .scheduled { Button("重新加载") { attempt += 1 }.buttonStyle(PrimaryButton()).padding() }
                    Spacer()
                } else if driver.success {
                    let result = driver.mode == .scheduled ? driver.store.lastResult?.outcome : nil
                    let ok = result == nil || result == .success || result == .already || result == .exempt
                    Spacer()
                    VStack(spacing:18) {
                        Image(systemName:ok ? "checkmark.circle.fill" : "exclamationmark.circle.fill")
                            .font(.system(size:54)).foregroundStyle(ok ? Color.teal : Color.orange)
                        Text(driver.progress).font(.title3.bold())
                        if let result { Text(result.detail).font(.subheadline).foregroundStyle(.secondary) }
                        Button("完成") { dismiss() }.buttonStyle(PrimaryButton())
                    }.multilineTextAlignment(.center).padding(26)
                    Spacer()
                } else {
                    WebSurface(browser:driver.browser)
                        .allowsHitTesting(driver.mode != .scheduled)
                        .accessibilityHidden(driver.mode == .scheduled)
                }
            }
            .navigationTitle(driver.mode.title).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement:.cancellationAction) {
                    Button(driver.mode == .scheduled && !driver.success ? "停止" : "关闭") { driver.cancel(); dismiss() }
                }
            }
            .alert("请核对课表变动",isPresented:Binding(get:{driver.challenge != nil},set:{_ in})) {
                Button("保留原表",role:.cancel) { driver.cancel(); dismiss() }
                Button("确认更新") { driver.accept() }
            } message: { Text(driver.challenge ?? "") }
        }
        .task(id:attempt) { await driver.start() }
        .onDisappear { driver.cancel() }
        .onChange(of: scene) { _, next in
            if next == .background && driver.mode == .scheduled && !driver.success {
                driver.cancel(); dismiss()
            }
        }
    }
}
