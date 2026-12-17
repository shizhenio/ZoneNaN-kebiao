import WebKit
import Foundation

extension PortalDriver {
    func inspectDuty() async throws {
        let scheduled = mode == .scheduled
        let source = try Adapter.duty(scheduled: scheduled)
        var flow = DutyFlow(day: Campus.iso(Date()))
        let began = uptime
        var redirected = false, selected = false, observed = false
        var firstLogin: Double?, seenSince: Double?
        while true {
            try ensureLive()
            let now = Date()
            if Campus.iso(now) != flow.day {
                if scheduled { finishDuty(claimed ? .uncertain : .window); return }
                throw CampusError.wait
            }
            if scheduled && uptime - began > 94 { finishDuty(flow.timeout); return }
            if SchoolSite.host(browser.url) == SchoolSite.login {
                if firstLogin == nil { firstLogin = uptime }
                if scheduled, uptime - (firstLogin ?? uptime) > 4 { throw CampusError.login }
                progress = "请在 ca.csu.edu.cn 完成学校登录。"
            } else if !browser.isLoading && SchoolSite.isH5(browser.url) {
                let onRoute = SchoolSite.isCheckIn(browser.url)
                let args: [String: Any]
                if scheduled {
                    if flow.command == "submit" {
                        guard onRoute, !claimed, await ReminderCenter.allowed(),
                              store.maySubmit(flow.day), flow.claim(now: Date()) else {
                            finishDuty(.notReady); return
                        }
                        try ensureLive()
                        guard try store.vault.claim(flow.day) else { finishDuty(.duplicate); return }
                        claimed = true
                        browser.isUserInteractionEnabled = false
                        progress = "正在提交，等待学校确认…"
                    }
                    args = ["cmd": flow.command, "day": flow.day, "clock": Campus.clock(Campus.minute(now)),
                            "expected": flow.window, "issued": Int(now.timeIntervalSince1970 * 1000)]
                } else {
                    args = ["day": flow.day, "showCalendar": onRoute && mode != .manual && !selected]
                }
                if let reply = try await evaluate(source, args, as: DutyPage.self) {
                    if reply.page == "home" && !redirected && !claimed {
                        redirected = true
                        browser.load(URLRequest(url: SchoolSite.checkIn))
                        try await rest(0.75)
                        continue
                    }
                    if SchoolSite.isCheckIn(browser.url) {
                        if seenSince == nil { seenSince = uptime }
                        if reply.page == "calendar" || reply.page == "duty" {
                            if reply.status != nil || reply.window != nil || reply.days != nil {
                                store.update(reply)
                                observed = true
                            }
                            if scheduled {
                                if let outcome = flow.consume(reply, now: Date(), tick: uptime) {
                                    finishDuty(outcome); return
                                }
                                if !claimed { progress = "正在核对今日时段与住宿打卡记录…" }
                            } else {
                                if reply.switched == true || reply.page == "calendar" { selected = true }
                                if mode == .manual {
                                    progress = reply.status ?? "请核对实际位置和打卡时段，由你确认提交。"
                                } else {
                                    progress = reply.page == "calendar" ? "查看每日记录，关闭后保留今日摘要。" : "正在核对月度记录…"
                                }
                                if mode == .status, observed,
                                   (reply.page == "calendar" && (reply.days ?? -1) >= 0 || uptime - (seenSince ?? uptime) > 12) {
                                    success = true; progress = "已更新今日状态"; return
                                }
                            }
                        }
                    } else if claimed { finishDuty(.uncertain); return }
                } else if claimed && flow.command == "submit" {
                    finishDuty(.uncertain); return
                }
            }
            if !scheduled && !observed && uptime - began > 25 {
                progress = "请在学校页面完成登录，或在服务大厅选择「平安打卡」。"
            }
            if !scheduled && !observed && uptime - began > 900 { throw CampusError.wait }
            try await rest(scheduled ? 0.65 : (observed && mode == .manual ? 1.4 : 0.65))
        }
    }
}
