#if DEBUG && targetEnvironment(simulator)
import Foundation
import WebKit
import WidgetKit
import UserNotifications

@MainActor
enum SimulatorChecks {
    private static let docs = FileManager.default.urls(for:.documentDirectory,in:.userDomainMask)[0]

    static func run() async {
        var lines: [String] = []
        do {
            let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
            let vault = CampusVault(testRoot:root)
            var demo = Sample.timetable()
            demo.accountTag = try vault.tag(for:"000001")
            guard try vault.tag(for:"000001") == demo.accountTag, try vault.tag(for:"000002") != demo.accountTag
            else { throw CampusError.mismatch }
            try vault.save(demo)
            guard try vault.load() == demo else { throw CampusError.storage }
            let file = root.appendingPathComponent("timetable.gcm")
            var data = try Data(contentsOf:file)
            guard data.range(of:Data("高等数学".utf8)) == nil else { throw CampusError.storage }
            var stopped = demo
            stopped.stopped.insert(stopped.personal[0].id)
            try vault.save(stopped)
            guard vault.hasBackup, try vault.restore() == demo else { throw CampusError.storage }
            data[0] ^= 1
            try data.write(to:file)
            guard (try? vault.load()) == nil else { throw CampusError.storage }
            let day = Campus.iso(Date())
            guard try vault.claim(day), try !vault.claim(day) else { throw CampusError.invalid }
            try vault.eraseCalendar()
            lines.append("PASS Keychain, AES.GCM round trip, backup, tamper detection, duplicate guard")
            #if !STANDALONE
            if WidgetStorage.folder != nil {
                let previous = WidgetStorage.load()
                defer { try? WidgetStorage.save(previous ?? WidgetSnapshot(plan:Schedule(),official:false,now:Date())) }
                try WidgetStorage.save(WidgetSnapshot(plan:stopped,official:false,now:Date()))
                guard let shared = WidgetStorage.load(), shared.courses.count == 307,
                      shared.courses.allSatisfy({ $0.teacher.isEmpty }) else { throw CampusError.storage }
                lines.append("PASS App Group snapshot write and read in simulator app")
            } else {
                lines.append("SKIP shared container unavailable with local simulator signature")
            }
            #endif
            for minute in [0, 1, 480, 720, 1260, 1439] {
                let trigger = ReminderCenter.trigger(at:minute)
                guard trigger.repeats, let nextTime = trigger.nextTriggerDate(),
                      Campus.minute(nextTime) == minute else { throw CampusError.invalid }
            }
            lines.append("PASS six repeating notification triggers in Asia/Shanghai")
            let config = WKWebViewConfiguration()
            config.websiteDataStore = .nonPersistent()
            let web = WKWebView(frame:CGRect(x:0,y:0,width:390,height:750),configuration:config)
            for name in ["school","checkin"] {
                let url = docs.appendingPathComponent(name + ".html")
                guard FileManager.default.fileExists(atPath:url.path) else { throw CampusError.missing }
                web.loadFileURL(url,allowingReadAccessTo:url)
                var message = ""
                for _ in 0..<100 {
                    try await Task.sleep(nanoseconds:100_000_000)
                    if !web.isLoading, web.url?.lastPathComponent == url.lastPathComponent,
                       let result = try? await web.evaluateJavaScript("document.body.textContent.trim()") as? String,
                       result.hasPrefix("PASSED ") || result.hasPrefix("FAIL ") {
                        message = result; break
                    }
                }
                lines.append("WebKit " + name + " " + String(message.prefix(120)))
                guard message.hasPrefix("PASSED ") else { throw CampusError.invalid }
            }
            // The real adapters must also reject a document outside the campus origins.
            let tests: [(String,[String:Any])] = [
                (try Adapter.academic(),["task":["op":"identify"]]),
                (try Adapter.duty(scheduled:false),["showCalendar":false,"day":"2026-12-17"]),
                (try Adapter.duty(scheduled:true),["cmd":"read","clock":"21:00","day":"2026-12-17","expected":"","issued":0])
            ]
            for (index,item) in tests.enumerated() {
                let reply = try await web.callAsyncJavaScript(item.0,arguments:item.1,in:nil,contentWorld:.defaultClient)
                if index == 0 {
                    guard let obj = reply as? [String:Any], obj["state"] as? String == "outside" else { throw CampusError.navigate }
                } else if reply != nil && !(reply is NSNull) { throw CampusError.navigate }
            }
            lines.append("PASS bundled adapters rejected local page in isolated content world")
            lines.append("PASS simulator")
        } catch {
            lines.append("FAIL simulator " + String(describing:type(of:error)) + " " + String(error.localizedDescription.prefix(120)))
        }
        try? lines.joined(separator:"\n").appending("\n").write(to:docs.appendingPathComponent("test-result.txt"),atomically:true,encoding:.utf8)
    }
}
#endif
