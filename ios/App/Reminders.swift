import Foundation
import Combine
import UserNotifications
import UIKit
import AppIntents

@MainActor
final class EntryRouter: ObservableObject {
    static let shared = EntryRouter()
    enum Destination { case checkIn, attempt, sync }
    @Published var request: Destination?
}

final class NotificationDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .list, .sound])
    }
    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        let running = response.notification.request.identifier == ReminderCenter.scheduleID
        Task { @MainActor in
            EntryRouter.shared.request = running ? .attempt : .checkIn
            completionHandler()
        }
    }
}

enum ReminderCenter {
    static let scheduleID = "campus.schedule"
    static let reminderID = "campus.reminder"
    static var center: UNUserNotificationCenter { .current() }

    static func allowed() async -> Bool {
        let permission = await center.notificationSettings().authorizationStatus
        return permission == .authorized || permission == .provisional || permission == .ephemeral
    }
    static func authorize() async -> Bool {
        if await allowed() { return true }
        return (try? await center.requestAuthorization(options: [.alert, .sound, .badge])) == true
    }
    static func setDaily(automatic: Bool, minute: Int, enabled: Bool) async throws {
        let id = automatic ? scheduleID : reminderID
        if !enabled {
            center.removePendingNotificationRequests(withIdentifiers: [id])
            center.removeDeliveredNotifications(withIdentifiers: [id])
            return
        }
        guard (0..<1440).contains(minute), await authorize() else { throw NoticeError.permission }
        let content = UNMutableNotificationContent()
        content.title = automatic ? "到打卡时间了" : "平安打卡提醒"
        content.body = automatic ? "请解锁并打开，核对今天的记录。仅在设定时间后 15 分钟内尝试。" : "打开智慧学工，查看今日校内住宿记录。"
        content.sound = .default
        let trigger = Self.trigger(at:minute)
        try await center.add(UNNotificationRequest(identifier: id, content: content, trigger: trigger))
    }
    static func trigger(at minute: Int) -> UNCalendarNotificationTrigger {
        var pieces = DateComponents()
        pieces.calendar = Campus.calendar
        pieces.timeZone = Campus.zone
        pieces.hour = minute / 60
        pieces.minute = minute % 60
        return UNCalendarNotificationTrigger(dateMatching: pieces, repeats: true)
    }
    enum NoticeError: Error { case permission }
    static func send(title: String, message: String, identifier: String) async throws {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = message
        content.sound = .default
        try await center.add(UNNotificationRequest(identifier: identifier, content: content, trigger: nil))
    }
}

struct CheckInIntent: AppIntent {
    static var title: LocalizedStringResource = "按计划核对打卡"
    static var description = IntentDescription("打开 ZoneNaN，按已启用的本机计划核对今日状态。iPhone 可能需要解锁。")
    static var openAppWhenRun: Bool = true
    static var authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor func perform() async throws -> some IntentResult {
        EntryRouter.shared.request = .attempt
        return .result()
    }
}

struct RefreshCoursesIntent: AppIntent {
    static var title: LocalizedStringResource = "同步课表"
    static var openAppWhenRun = true

    @MainActor func perform() async throws -> some IntentResult {
        EntryRouter.shared.request = .sync
        return .result()
    }
}

struct CampusShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: CheckInIntent(), phrases: ["用\(.applicationName)核对打卡"],
                    shortTitle: "核对打卡", systemImageName: "checkmark.circle")
        AppShortcut(intent: RefreshCoursesIntent(), phrases: ["用\(.applicationName)同步课表"],
                    shortTitle: "同步课表", systemImageName: "arrow.triangle.2.circlepath")
    }
}
