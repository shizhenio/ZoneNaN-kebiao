import SwiftUI
import UniformTypeIdentifiers

struct CalendarFile: FileDocument {
    static let type = UTType(filenameExtension:"ics") ?? UTType(importedAs:"com.apple.ical.ics",conformingTo:.data)
    static var readableContentTypes: [UTType] { [type] }
    let data: Data
    init(_ data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws { data = configuration.file.regularFileContents ?? Data() }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents:data) }
}

struct ExportButton: View {
    @EnvironmentObject private var store: CampusStore
    @State private var output: CalendarFile?
    @State private var show = false
    var body: some View {
        Button {
            let courses = store.plan.courses(official:store.officialView,includeStopped:false)
            guard !courses.isEmpty else { store.notice = "暂无可导出的课程。"; return }
            output = CalendarFile(CalendarExport.render(courses,now:Date()))
            show = true
        } label: {
            MenuLine(icon:"square.and.arrow.up",text:"导出日历文件",detail:".ics")
        }.buttonStyle(.plain).disabled(store.demo || !store.stored.hasData)
            .fileExporter(isPresented:$show,document:output,contentType:CalendarFile.type,defaultFilename:"ZoneNaN-\(Campus.term)") {
                result in
                if case .failure = result { store.notice = "保存日历文件时出错，请重新选择文件夹。" }
                output = nil
            }
    }
}

struct SyncView: View {
    enum Action: String, Identifiable {
        case logout = "退出学校登录", reset = "清除本机数据", restore = "恢复上次备份"
        var id: String { rawValue }
        var message: String {
            switch self {
            case .logout: return "退出学校网页，同时关闭自动同步和定时打卡。保留本机课表及单独设置的提醒。"
            case .reset: return "清除本机课表、备份、登录和通知设置。保留当天防重复打卡标记。换账号前请先导出日历。"
            case .restore: return "用上次保留的课表替换当前课表，并暂停自动检查。"
            }
        }
    }
    @EnvironmentObject private var store: CampusStore
    @State private var action: Action?
    private var sync: some View {
        VStack(alignment:.leading,spacing:13) {
            Label("中南大学   /   \(Campus.term)",systemImage:"building.columns").font(.subheadline.bold())
            Text(store.stored.linked ? "课表已保存" : "连接学校课表")
                .font(.system(size:26,weight:.bold))
            if let sync = store.stored.lastSync {
                Text("最近更新  \(Campus.stamp(sync))").font(.subheadline)
                Text("已同步 \(store.stored.updated.count) 周  ·  学校 \(store.stored.school.count) 次  ·  手动 \(store.stored.personal.count) 次")
                    .font(.footnote)
            } else {
                Text("首次登录后将读取本学期 \(Campus.weekCount) 周的课表。").font(.subheadline)
            }
            Button { store.beginSync(.near) } label: {
                Label(store.stored.linked ? "同步本周和下周" : "登录学校并同步",systemImage:"arrow.triangle.2.circlepath")
            }.buttonStyle(PrimaryButton(white:true)).disabled(store.readError || store.refreshing)
        }.foregroundStyle(.white).padding(19)
            .background(LinearGradient(colors:[Color(campusHex:0x224CC0), Color(campusHex:0x436FE8)],
                                       startPoint:.bottomLeading,endPoint:.topTrailing),in:RoundedRectangle(cornerRadius:24))
    }
    private var options: some View {
        VStack(alignment:.leading,spacing:14) {
            Toggle("自动同步",isOn:Binding(get:{store.autoSync},set:{store.setAutoSync($0)})).font(.headline)
            Text("打开应用时核对本周和下周，5 分钟内不重复。持续使用时按下面的间隔检查。")
                .font(.subheadline).foregroundStyle(.secondary).lineSpacing(3)
            Divider()
            HStack {
                Text("前台检查间隔")
                Spacer()
                Picker("检查间隔",selection:Binding(get:{store.interval},set:{store.setInterval($0)})) {
                    ForEach([15,30,60,120],id:\.self) { n in Text("\(n) 分钟").tag(n) }
                }.labelsHidden().disabled(!store.autoSync)
            }
        }.card().disabled(store.readError)
    }
    var body: some View {
        Screen {
            Text("学校同步").font(.largeTitle.bold())
            sync
            if store.demo { Text("更新前会退出示例。").font(.footnote).foregroundStyle(.secondary) }
            if !store.activity.isEmpty {
                Text(store.activity).font(.subheadline.weight(.medium)).foregroundStyle(Color.brand).card(14)
            }
            if store.stored.linked {
                options
                SectionTitle("按周更新")
                HStack(spacing:12) {
                    Button("第 \(store.week) 周") { store.beginSync(.week(store.week)) }
                        .buttonStyle(PrimaryButton(white:true))
                    Button("全学期") { store.beginSync(.all) }.buttonStyle(PrimaryButton(white:true))
                }.disabled(store.refreshing || store.readError || store.demo)
                Text("在周课表中选好周次，再单独更新。同步时保留个人加课和停课。")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            SectionTitle("本机数据")
            VStack(spacing:10) {
                ExportButton()
                Divider()
                if store.vault.hasBackup {
                    Button { action = .restore } label: { MenuLine(icon:"clock.arrow.circlepath",text:"恢复上次备份") }
                    Divider()
                }
                Button { action = .logout } label: { MenuLine(icon:"person.crop.circle",text:"退出学校登录") }
                Divider()
                Button { action = .reset } label: {
                    MenuLine(icon:"trash",text:"清除本机数据",destructive:true)
                }
            }.buttonStyle(.plain).card().disabled(store.demo || store.refreshing)
            Text("登录在学校 HTTPS 网页进行，登录状态由系统 WebKit 管理。课表在设备上加密保存。日历导出包含课程、任课教师和地点，导出后不会自动更新。")
                .font(.footnote).foregroundStyle(.secondary).lineSpacing(4)
            Text("ZoneNaN 课表  ·  iOS \(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "")")
                .font(.footnote).foregroundStyle(.secondary).frame(maxWidth:.infinity)
        }
        .alert(item:$action) { choice in
            Alert(title:Text(choice.rawValue),message:Text(choice.message),
                  primaryButton:.destructive(Text(choice.rawValue)) {
                    if choice == .restore { store.restore() }
                    else { Task { await store.clear(reset:choice == .reset) } }
                  },secondaryButton:.cancel(Text("取消")))
        }
    }
}
