import Foundation
import WebKit

private struct AcademicReply: Decodable {
    struct Cell: Decodable, Equatable {
        let day: Int
        let range: String
        let name: String
    }
    let state: String
    var term: String?
    var student: String?
    var week: Int?
    var slots: [Cell]?
    var room: String?
    var teacher: String?
}

extension PortalDriver {
    func importWeeks(_ scope: SyncScope) async throws {
        let source = try Adapter.academic()
        let original = store.stored
        let wanted = Campus.targetWeeks(original.linked ? scope : .all, now: Date())
        guard !wanted.isEmpty else { throw CampusError.invalid }
        store.markSync()
        var authority = ""
        let started = uptime
        var redirected = false
        var loginSince: Double?
        var atCenter: Double?

        func request(_ op: String, week: Int = 0, extra: [String: Any] = [:]) async throws -> AcademicReply {
            var args = extra
            args["op"] = op
            args["term"] = Campus.term
            if op != "identify" { args["student"] = authority; args["week"] = week }
            guard let answer = try await evaluate(source, ["task": args], as: AcademicReply.self) else {
                throw CampusError.invalid
            }
            switch answer.state {
            case "owner": throw CampusError.mismatch
            case "term": throw CampusError.term
            case "outside", "blocked", "layout", "changed": throw CampusError.invalid
            case "ok", "wait", "clicked", "same": break
            default: throw CampusError.invalid
            }
            if op != "identify" && answer.state != "wait" && answer.student != authority {
                throw CampusError.mismatch
            }
            return answer
        }

        while authority.isEmpty {
            try ensureLive()
            let host = SchoolSite.host(browser.url)
            if host == SchoolSite.login {
                if loginSince == nil { loginSince = uptime }
                if mode.silent, uptime - (loginSince ?? uptime) > 4 { throw CampusError.login }
                progress = "请在 ca.csu.edu.cn 完成学校登录。"
            } else if SchoolSite.isSchedule(browser.url) && !browser.isLoading {
                if atCenter == nil { atCenter = uptime }
                progress = "正在核对教务账号…"
                let identity = try await request("identify")
                if identity.state == "ok", let value = identity.student, !value.isEmpty {
                    authority = value
                    break
                }
                if uptime - (atCenter ?? uptime) > 30 { throw CampusError.invalid }
            } else if host == SchoolSite.timetable, !browser.isLoading, !redirected, uptime - started > 1.5 {
                redirected = true
                browser.load(URLRequest(url: SchoolSite.academicURL))
            }
            if uptime - started > (mode.silent ? 40 : 900) { throw CampusError.wait }
            try await rest(0.45)
        }
        let tag = try store.vault.tag(for: authority)
        guard !original.linked || original.accountTag == tag else { throw CampusError.mismatch }

        func stableWeek(_ week: Int) async throws -> [AcademicReply.Cell] {
            let began = uptime
            var choosing = false
            while true {
                guard uptime - began < 15 else { throw CampusError.wait }
                let reply = try await request(choosing ? "choose" : "open", week: week)
                if reply.state == "same" { break }
                if reply.state == "clicked" {
                    if choosing { try await rest(0.64); break }
                    choosing = true
                }
                try await rest(0.36)
            }
            let opened = uptime
            var previous: [AcademicReply.Cell]?
            var since = uptime
            while uptime - opened < 18 {
                let reply = try await request("read", week: week)
                if reply.state == "ok", reply.week == week, reply.term == Campus.term, let cells = reply.slots {
                    guard cells.count <= 84 else { throw CampusError.invalid }
                    if previous != cells { previous = cells; since = uptime }
                    else if uptime - since >= (cells.isEmpty ? 2.2 : 1.05) { return cells }
                } else { previous = nil }
                try await rest(0.36)
            }
            throw CampusError.wait
        }

        let ranges = ["01-02","03-04","05-06","07-08","09-10","11-12"]
        var collected = [WeekUpdate]()
        for (number, week) in wanted.enumerated() {
            progress = "正在读取第 \(week) 周  ·  \(number + 1) / \(wanted.count)"
            fraction = Double(number) / Double(wanted.count)
            let cells = try await stableWeek(week)
            var rows = [Course]()
            for (index, cell) in cells.enumerated() {
                guard let block = ranges.firstIndex(of: cell.range) else { throw CampusError.invalid }
                var course = Course(week: week, day: cell.day, block: block, name: cell.name)
                guard course.valid else { throw CampusError.invalid }
                progress = "第 \(week) 周  ·  正在核对教室 \(index + 1) / \(cells.count)"
                fraction = (Double(number) + Double(index) / Double(cells.count)) / Double(wanted.count)
                let fields: [String: Any] = ["index": index, "name": cell.name, "day": cell.day, "range": cell.range]
                let entering = try await request("enter", week: week, extra: fields)
                guard entering.state == "clicked" else { throw CampusError.invalid }
                let hovered = uptime
                repeat {
                    try await rest(0.2)
                    let detail = try await request("detail", week: week, extra: fields)
                    if detail.state == "ok", let room = detail.room, let teacher = detail.teacher {
                        course.room = room; course.teacher = teacher; course.confirmed = true
                        break
                    }
                } while uptime - hovered < 1.8
                _ = try await request("leave", week: week, extra: fields)
                try await rest(0.2)
                rows.append(course)
            }
            let verified = try await request("read", week: week)
            guard verified.state == "ok", verified.week == week, verified.term == Campus.term,
                  verified.slots == cells else { throw CampusError.invalid }
            collected.append(WeekUpdate(index: week, courses: rows))
        }
        try ensureLive()
        fraction = 1
        let result = try MergeResult.merge(collected, requested: wanted, tag: tag, into: original, now: Date())
        if !result.review.isEmpty {
            if mode.silent { throw CampusError.largeChange }
            ask(result, prior: original)
            return
        }
        try store.commit(result, original: original)
        success = true
        progress = "已保存 \(wanted.count) 周课表，共 \(result.plan.school.count) 节"
        if mode.silent { store.refreshing = false }
    }
}
