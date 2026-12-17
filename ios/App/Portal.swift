import SwiftUI
import WebKit
import UIKit

struct WebSurface: UIViewRepresentable {
    let browser: WKWebView
    func makeUIView(context: Context) -> WKWebView { browser }
    func updateUIView(_ uiView: WKWebView, context: Context) {}
}

enum Adapter {
    static func script(_ name: String) throws -> String {
        guard let file = Bundle.main.url(forResource: name, withExtension: "js"),
              let text = try? String(contentsOf: file, encoding: .utf8) else { throw CampusError.missing }
        return text
    }
    static func academic() throws -> String {
        "return (\n" + (try script("school")).replacingOccurrences(of: "__TASK__", with: "task") + "\n);"
    }
    static func duty(scheduled: Bool) throws -> String {
        let read = try script("checkin")
        if scheduled {
            let auto = try script("auto-duty")
            return "return (\n" + auto + "\n)(\n" + read + "\n, cmd, day, clock, expected, issued);"
        }
        return "return (\n" + read + "\n)(showCalendar, day);"
    }
}

@MainActor
final class PortalDriver: NSObject, ObservableObject, WKNavigationDelegate, WKUIDelegate {
    let browser: WKWebView
    let mode: PortalMode
    let store: CampusStore
    @Published var domain = ""
    @Published var progress = "正在打开学校服务…"
    @Published var fraction: Double?
    @Published var issue: String?
    @Published var success = false
    @Published var challenge: String?
    var claimed = false
    var stopped = false
    private var running = false
    private var pending: (MergeResult, Schedule)?
    private var loadProblem: CampusError?
    var uptime: Double { ProcessInfo.processInfo.systemUptime }

    init(mode: PortalMode, store: CampusStore) {
        self.mode = mode
        self.store = store
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .default()
        config.preferences.javaScriptCanOpenWindowsAutomatically = false
        config.defaultWebpagePreferences.preferredContentMode = mode.academic ? .desktop : .mobile
        browser = WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 720), configuration: config)
        super.init()
        browser.navigationDelegate = self
        browser.uiDelegate = self
        browser.allowsBackForwardNavigationGestures = false
        browser.allowsLinkPreview = false
        browser.isInspectable = false
    }

    func start() async {
        guard !stopped, !running, !store.preview else { return }
        #if DEBUG && targetEnvironment(simulator)
        if ProcessInfo.processInfo.environment["ZONENAN_UI_SUITE"] != nil {
            issue = "离线界面测试不会连接学校。"
            return
        }
        #endif
        running = true
        defer { running = false }
        issue = nil; success = false; loadProblem = nil; pending = nil; challenge = nil
        fraction = nil
        progress = "正在打开学校服务…"
        browser.load(URLRequest(url: mode.academic ? SchoolSite.academicURL : SchoolSite.entry))
        do {
            try await rest(0.4)
            if case .schedule(let scope, _) = mode { try await importWeeks(scope) }
            else { try await inspectDuty() }
        } catch {
            if stopped || Task.isCancelled { return }
            if mode == .scheduled {
                let result: DutyOutcome
                if claimed { result = .uncertain }
                else if let e = error as? CampusError, e == .login { result = .auth }
                else if let e = error as? CampusError, e == .wait { result = .timeout }
                else { result = .unknown }
                finishDuty(result)
            } else {
                let reason = (error as? CampusError)?.errorDescription ?? "学校页面加载失败，请检查网络和登录状态。"
                issue = reason
                if mode.silent {
                    store.activity = reason
                    if let e = error as? CampusError, [.login, .mismatch, .largeChange, .term].contains(e) {
                        store.setAutoSync(false)
                    }
                    store.refreshing = false
                }
            }
        }
    }

    func cancel() {
        guard !stopped else { return }
        stopped = true
        pending = nil
        if mode == .scheduled { store.finish(claimed ? .uncertain : .interrupted) }
        browser.stopLoading()
        browser.navigationDelegate = nil
        browser.uiDelegate = nil
    }

    func ask(_ result: MergeResult, prior: Schedule) {
        pending = (result, prior)
        let weeks = result.review.sorted().map(String.init).joined(separator: "、")
        challenge = "第 \(weeks) 周课程明显减少或变化。\n\(result.delta)。\n确认后会保留上一份课表备份。"
    }
    func accept() {
        guard let (result, original) = pending, !stopped else { return }
        pending = nil; challenge = nil
        do {
            try store.commit(result, original: original)
            progress = store.activity; success = true
        } catch { issue = "本机课表已变更或写入失败，请重新同步。" }
    }
    func finishDuty(_ outcome: DutyOutcome) {
        guard !stopped else { return }
        store.finish(outcome)
        progress = outcome.title
        success = true
    }
    func ensureLive() throws {
        try Task.checkCancellation()
        guard !stopped && !store.loggingOut else { throw CampusError.cancelled }
        if let problem = loadProblem { throw problem }
        if mode.silent && (!store.autoSync || !store.refreshing) { throw CampusError.cancelled }
    }
    func rest(_ seconds: Double) async throws {
        try ensureLive()
        try await Task.sleep(nanoseconds: UInt64(seconds * 1_000_000_000))
        try ensureLive()
    }

    func evaluate<Response: Decodable>(_ script: String, _ arguments: [String: Any],
                                       as: Response.Type) async throws -> Response? {
        try ensureLive()
        let permitted = mode.academic ? SchoolSite.isSchedule : SchoolSite.isH5
        guard permitted(browser.url) else { throw CampusError.navigate }
        let result = try await browser.callAsyncJavaScript(script, arguments: arguments,
                                                            in: nil, contentWorld: .defaultClient)
        try ensureLive()
        guard permitted(browser.url) else { throw CampusError.navigate }
        guard let result, !(result is NSNull) else { return nil }
        guard JSONSerialization.isValidJSONObject(result) else { throw CampusError.invalid }
        let bytes = try JSONSerialization.data(withJSONObject: result)
        guard bytes.count <= 200_000 else { throw CampusError.invalid }
        return try JSONDecoder().decode(Response.self, from: bytes)
    }

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        if action.targetFrame?.isMainFrame == false {
            let scheme = action.request.url?.scheme?.lowercased()
            decisionHandler(scheme == "https" || scheme == "about" ? .allow : .cancel)
            return
        }
        guard !stopped, let url = action.request.url, SchoolSite.allows(url, forCalendar: mode.academic) else {
            if !stopped { loadProblem = .navigate }
            decisionHandler(.cancel)
            return
        }
        domain = SchoolSite.host(url) ?? ""
        if domain == SchoolSite.login && !mode.silent && mode != .scheduled {
            progress = "请在学校统一身份认证页完成登录。"
        }
        if action.targetFrame == nil {
            decisionHandler(.cancel)
            webView.load(action.request)
        } else { decisionHandler(.allow) }
    }
    func webView(_ webView: WKWebView, decidePolicyFor response: WKNavigationResponse,
                 decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
        guard response.isForMainFrame else { decisionHandler(.allow); return }
        guard response.canShowMIMEType, SchoolSite.allows(response.response.url, forCalendar: mode.academic) else {
            loadProblem = .navigate
            decisionHandler(.cancel)
            return
        }
        decisionHandler(.allow)
    }
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        domain = SchoolSite.host(webView.url) ?? ""
    }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        if (error as NSError).code != NSURLErrorCancelled { loadProblem = .wait }
    }
    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        if (error as NSError).code != NSURLErrorCancelled { loadProblem = .wait }
    }
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { loadProblem = .wait }
    func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping () -> Void) {
        displayPrompt(message, frame: frame, confirm: false) { _ in completionHandler() }
    }
    func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (Bool) -> Void) {
        displayPrompt(message, frame: frame, confirm: true, done: completionHandler)
    }
    private func displayPrompt(_ text: String, frame: WKFrameInfo, confirm: Bool, done: @escaping (Bool) -> Void) {
        guard !mode.silent, mode != .scheduled, frame.isMainFrame, !stopped,
              SchoolSite.allows(browser.url, forCalendar: mode.academic),
              var root = browser.window?.rootViewController else {
            done(false); return
        }
        while let presented = root.presentedViewController { root = presented }
        let alert = UIAlertController(title: domain, message: String(text.prefix(450)), preferredStyle: .alert)
        if confirm { alert.addAction(UIAlertAction(title: "取消", style: .cancel) { _ in done(false) }) }
        alert.addAction(UIAlertAction(title: "确定", style: .default) { _ in done(true) })
        root.present(alert, animated: true)
    }
}
