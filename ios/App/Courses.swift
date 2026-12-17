import SwiftUI

struct CourseDetails: View {
    @EnvironmentObject private var store: CampusStore
    let row: Course
    @State private var removing = false
    @State private var error: String?
    private var manual: Bool { store.stored.personal.contains { $0.id == row.id } }
    private var stopped: Bool { store.plan.stopped.contains(row.id) }

    private func apply(removing: Bool = false) {
        var plan = store.stored
        if removing {
            plan.personal.removeAll { $0.id == row.id }
            plan.stopped.remove(row.id)
        } else if stopped {
            plan.stopped.remove(row.id)
        } else {
            plan.stopped.insert(row.id)
        }
        do { try store.save(plan); store.panel = nil }
        catch { self.error = error.localizedDescription }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    VStack(alignment:.leading,spacing:10) {
                        Label(store.demo ? "示例课程" : manual ? "手动添加" : "学校排课",systemImage:"book.closed.fill")
                            .font(.caption.weight(.bold)).foregroundStyle(Color.brand)
                        Text(row.name).font(.title2.bold()).textSelection(.enabled)
                        Text("第 \(row.week) 周  ·  \(Campus.title(row.date))").font(.subheadline).foregroundStyle(.secondary)
                    }.padding(.vertical,6)
                    LabeledContent(row.sections,value:row.time)
                    LabeledContent("上课地点",value:row.place).textSelection(.enabled)
                    if !row.teacher.isEmpty { LabeledContent("任课教师",value:row.teacher) }
                    if stopped { Label("个人课表已标记停课",systemImage:"pause.circle").foregroundStyle(.orange) }
                }
                Button("查看当天日程",systemImage:"calendar") {
                    store.selected = row.date; store.tab = .agenda; store.panel = nil
                }
                if !store.demo && !store.officialView {
                    Section {
                        Button(stopped ? "恢复这节课" : "标记这节课停课",
                               systemImage:stopped ? "arrow.uturn.backward" : "pause.circle") { apply() }
                            .accessibilityIdentifier(stopped ? "course-resume" : "course-pause")
                        if manual { Button("删除这节课",role:.destructive) { removing = true } }
                    } footer: {
                        Text("只影响个人课表中这一天的这节课。停课后，下一节课和桌面组件会跳过它。")
                    }
                }
                if let error { Text(error).foregroundStyle(.red) }
            }
            .navigationTitle("课程详情").navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("完成") { store.panel = nil }.accessibilityIdentifier("details-done") }
            .confirmationDialog("确认删除手动添加的这节课？",isPresented:$removing,titleVisibility:.visible) {
                Button("删除",role:.destructive) { apply(removing:true) }
            }
        }
    }
}

struct AddCourseView: View {
    @EnvironmentObject private var store: CampusStore
    @State private var name = ""
    @State private var room = ""
    @State private var teacher = ""
    @State private var weekday = 1
    @State private var block = 0
    @State private var first = 1
    @State private var last = 1
    @State private var frequency = 0
    @State private var error: String?
    @State private var initialized = false
    private var weeks: [Int] {
        (first...max(first,last)).filter { frequency == 0 || $0 % 2 == frequency % 2 }
    }
    private func clean(_ text: String) -> String { text.trimmingCharacters(in:.whitespacesAndNewlines) }
    private func add() {
        let rows = weeks.map {
            Course(week:$0,day:weekday,block:block,name:clean(name),room:clean(room),teacher:clean(teacher))
        }
        guard let start = rows.first, rows.allSatisfy(\.valid) else {
            error = "请检查周次、课程名和地点。每项最多 160 个字，不能包含网址或换行。"
            return
        }
        do {
            try store.save(store.stored.adding(rows))
            store.switchView(false)
            store.selected = start.date
            store.panel = nil
        } catch { self.error = error.localizedDescription }
    }
    var body: some View {
        NavigationStack {
            Form {
                Section("课程信息") {
                    TextField("课程名",text:$name).accessibilityIdentifier("course-name")
                    TextField("上课地点（可选）",text:$room).accessibilityIdentifier("course-room")
                    TextField("任课教师（可选）",text:$teacher)
                }
                Section("上课时间") {
                    Picker("星期",selection:$weekday) {
                        ForEach(1...7,id:\.self) { d in Text("周" + Campus.names[d-1]).tag(d) }
                    }
                    Picker("节次",selection:$block) {
                        ForEach(Campus.starts.indices,id:\.self) { b in
                            Text("第 \(b*2+1)–\(b*2+2) 节  ·  \(Campus.clock(Campus.starts[b]))").tag(b)
                        }
                    }
                }
                Section {
                    Stepper("从第 \(first) 周",value:$first,in:1...Campus.weekCount)
                        .onChange(of:first) { old, value in if last == old || last < value { last = value } }
                    Stepper("到第 \(last) 周",value:$last,in:first...Campus.weekCount)
                    Picker("上课频率",selection:$frequency) {
                        Text("每周").tag(0)
                        Text("单周").tag(1)
                        Text("双周").tag(2)
                    }.pickerStyle(.segmented)
                } footer: { Text("共添加 \(weeks.count) 次。课程只保存在本机个人课表中。") }
                if let error { Text(error).foregroundStyle(.red) }
            }
            .navigationTitle("添加课程").navigationBarTitleDisplayMode(.inline)
            .onAppear {
                if !initialized {
                    initialized = true
                    last = store.week; first = store.week; weekday = Campus.weekday(store.selected)
                }
            }
            .toolbar {
                ToolbarItem(placement:.cancellationAction) { Button("取消") { store.panel = nil } }
                ToolbarItem(placement:.confirmationAction) {
                    Button("保存",action:add).accessibilityIdentifier("save-course").disabled(clean(name).isEmpty || weeks.isEmpty)
                }
            }
        }
    }
}

struct CourseSearch: View {
    @EnvironmentObject private var store: CampusStore
    @State private var query = ""
    private var results: [Course] {
        let rows = store.plan.courses(official:store.officialView)
        let text = query.trimmingCharacters(in:.whitespacesAndNewlines)
        if text.isEmpty { return rows.filter { $0.week == store.week } }
        return rows.filter { row in [row.name,row.room,row.teacher].contains { $0.localizedCaseInsensitiveContains(text) } }
    }
    var body: some View {
        NavigationStack {
            let list = results
            List {
                Section(query.isEmpty ? "第 \(store.week) 周" : "全学期  ·  \(list.count) 条") {
                    ForEach(list) { row in
                        Button { store.panel = .course(row) } label: {
                            CourseRow(row:row, stopped:!store.officialView && store.plan.stopped.contains(row.id), showDay:true)
                        }.buttonStyle(.plain)
                    }
                }
            }
            .overlay { if list.isEmpty { ContentUnavailableView.search(text:query) } }
            .searchable(text:$query,placement:.navigationBarDrawer(displayMode:.always),prompt:"课程、教师、地点")
            .navigationTitle("搜索课表").navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("完成") { store.panel = nil } }
        }
    }
}

struct ConflictsView: View {
    @EnvironmentObject private var store: CampusStore
    let rows: [Course]
    var body: some View {
        NavigationStack {
            List(rows) { row in
                Button { store.panel = .course(row) } label: {
                    CourseRow(row:row, stopped:!store.officialView && store.plan.stopped.contains(row.id))
                }.buttonStyle(.plain)
            }
            .navigationTitle("同一时段的课程").navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("完成") { store.panel = nil } }
        }
    }
}
