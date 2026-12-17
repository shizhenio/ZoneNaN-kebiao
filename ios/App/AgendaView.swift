import SwiftUI

struct AgendaView: View {
    @EnvironmentObject private var store: CampusStore

    var body: some View {
        Screen {
            if store.readError {
                ContentUnavailableView("课表暂时无法打开", systemImage:"lock.trianglebadge.exclamationmark",
                                       description:Text("请先解锁设备。你也可以在同步页面恢复上次备份。"))
                Button("前往同步") { store.tab = .sync }.buttonStyle(PrimaryButton())
            } else if !store.plan.hasData {
                Welcome()
            } else {
                header
                DayStrip()
                if let row = store.plan.next(store.now, official:store.officialView) {
                    Button {
                        store.selected = row.date
                        store.panel = .course(row)
                    } label: {
                        NextCard(row:row, now:store.now)
                    }.buttonStyle(.plain)
                }
                let list = store.plan.on(store.selected, official:store.officialView)
                HStack {
                    SectionTitle(Campus.iso(store.selected) == Campus.iso(store.now) ? "今日安排" : "课程安排", "\(list.count) 节")
                    Spacer()
                    ModeChoice()
                    if !store.demo && !store.officialView {
                        Button { store.panel = .add } label: {
                            Image(systemName:"plus").font(.headline).roundAction("plus", label:"手动加课")
                        }
                    }
                }
                if list.isEmpty {
                    VStack(spacing:14) {
                        Image(systemName:"leaf").font(.largeTitle).foregroundStyle(Color.teal)
                        Text(Campus.inTerm(store.selected) ? "这一天没有安排" : "这一天不在当前学期内").font(.headline)
                        Button("查看周课表") { store.tab = .week }
                    }.frame(maxWidth:.infinity).card(24)
                } else {
                    VStack(spacing:0) {
                        ForEach(list) { row in
                            if row.id != list.first?.id { Divider().padding(.leading,70) }
                            Button { store.panel = .course(row) } label: {
                                CourseRow(row:row, stopped:!store.officialView && store.plan.stopped.contains(row.id))
                                    .padding(.vertical,15)
                            }.buttonStyle(.plain).accessibilityIdentifier("agenda-course")
                        }
                    }.padding(.horizontal,16).card(0)
                }
                if let time = store.plan.updated[Campus.week(store.selected)] {
                    Button { store.tab = .sync } label: {
                        Label("本周校方记录  ·  \(Campus.stamp(time))", systemImage:"checkmark.circle")
                            .font(.caption).foregroundStyle(.secondary).frame(maxWidth:.infinity)
                    }
                }
            }
        }
        .simultaneousGesture(DragGesture(minimumDistance:46).onEnded { value in
            guard store.plan.hasData, abs(value.translation.width) > abs(value.translation.height)*1.5 else { return }
            let next = Campus.plus(value.translation.width < 0 ? 1 : -1,store.selected)
            if Campus.inTerm(next) { store.selected = next }
        })
    }

    private var header: some View {
        HStack {
            VStack(alignment:.leading,spacing:5) {
                Text(Campus.title(store.selected)).font(.system(size:26,weight:.bold)).minimumScaleFactor(0.7).lineLimit(1)
                Button { store.panel = .chooseWeek } label: {
                    HStack(spacing:5) {
                        Text(Campus.inTerm(store.selected) ? "第 \(store.week) 周" : "学期之外")
                        Text("·  \(Campus.term)").lineLimit(1)
                        Image(systemName:"chevron.down").font(.caption2.bold())
                    }.font(.subheadline).foregroundStyle(.secondary)
                }
            }
            Spacer(minLength:3)
            if !Campus.calendar.isDate(store.selected,inSameDayAs:store.now) {
                Button("今天") { store.selected = store.now }.font(.subheadline.bold()).foregroundStyle(Color.brand)
            }
            Button { store.panel = .search } label: {
                Image(systemName:"magnifyingglass").font(.headline).roundAction("search",label:"搜索课程")
            }
            Button { store.panel = .chooseWeek } label: {
                Image(systemName:"calendar").font(.headline).roundAction("week",label:"选择教学周")
            }
        }
    }
}

struct Welcome: View {
    @EnvironmentObject private var store: CampusStore
    var body: some View {
        VStack(alignment:.leading,spacing:10) {
            Text("ZoneNaN").font(.headline).opacity(0.90)
            Text("我的课表").font(.system(size:32,weight:.bold))
            Text("中南大学  ·  \(Campus.term)").font(.subheadline.bold())
        }.foregroundStyle(.white).padding(21).frame(maxWidth:.infinity,minHeight:200,alignment:.leading)
            .background(CampusSky()).clipShape(RoundedRectangle(cornerRadius:26,style:.continuous))
        VStack(alignment:.leading,spacing:14) {
            Text("从学校获取课表").font(.title3.bold())
            Text("用学校统一身份认证登录，首次同步后即可离线查课。课表和账号标记都保存在本机。")
                .font(.subheadline).foregroundStyle(.secondary).lineSpacing(4).fixedSize(horizontal:false,vertical:true)
            Button { store.beginSync(.all) } label: {
                Label("直接登录学校查课",systemImage:"building.columns")
            }.buttonStyle(PrimaryButton())
            Button("先看看示例课表") { store.sample(true) }.accessibilityIdentifier("welcome-sample")
                .font(.subheadline.bold()).foregroundStyle(Color.brand).frame(maxWidth:.infinity).padding(.vertical,3)
        }.card()
        VStack(spacing:7) {
            Button { store.panel = .add } label: { MenuLine(icon:"plus.circle",text:"手动添加课程") }.accessibilityIdentifier("welcome-add")
            Divider()
            Button { store.tab = .checkIn } label: { MenuLine(icon:"checkmark.circle",text:"平安打卡",detail:"智慧学工") }
        }.buttonStyle(.plain).card()
        Label("只在 ca.csu.edu.cn 输入学校账号和密码",systemImage:"lock")
            .font(.footnote).foregroundStyle(.secondary).frame(maxWidth:.infinity)
    }
}

struct DayStrip: View {
    @EnvironmentObject private var store: CampusStore
    var body: some View {
        let start = Campus.monday(store.selected)
        HStack(spacing:3) {
            ForEach(0..<7, id:\.self) { offset in
                let date = Campus.plus(offset,start)
                let selected = Campus.calendar.isDate(date,inSameDayAs:store.selected)
                let today = Campus.calendar.isDate(date,inSameDayAs:store.now)
                let rows = store.plan.on(date,official:store.officialView)
                Button { store.selected = date } label: {
                    VStack(spacing:5) {
                        Text(today ? "今" : Campus.names[offset]).font(.caption.weight(.medium))
                        Text("\(Campus.calendar.component(.day,from:date))")
                            .font(.system(.title3,design:.rounded,weight:.bold))
                        HStack(spacing:3) {
                            ForEach(Array(rows.prefix(3))) { row in
                                Circle().fill(selected ? Color.white : Color.courseColors[row.tint]).frame(width:4,height:4)
                            }
                        }.frame(height:5)
                    }.frame(maxWidth:.infinity).padding(.vertical,9)
                        .foregroundStyle(selected ? Color.white : today ? Color.brand : Color.ink)
                        .background(selected ? Color.campusBlue : today ? Color.brand.opacity(0.10) : Color.clear,
                                    in:RoundedRectangle(cornerRadius:14,style:.continuous))
                }.buttonStyle(.plain).accessibilityLabel("\(Campus.title(date))，\(rows.count) 节课")
                    .accessibilityAddTraits(selected ? .isSelected : [])
            }
        }.card(8)
    }
}

struct NextCard: View {
    let row: Course
    let now: Date
    private var label: String {
        if row.start <= now { return "正在上课  ·  \(max(1,Int(ceil(row.end.timeIntervalSince(now)/60)))) 分钟后下课" }
        let mins = max(1,Int(ceil(row.start.timeIntervalSince(now)/60)))
        guard Campus.calendar.isDate(row.date,inSameDayAs:now) else { return "下一节课  ·  " + Campus.relative(row.date,to:now) }
        if mins < 60 { return "下一节课  ·  \(mins) 分钟后" }
        return "下一节课  ·  \(mins/60) 小时 \(mins%60) 分钟后"
    }
    var body: some View {
        VStack(alignment:.leading,spacing:10) {
            Text(label).font(.caption.weight(.bold)).padding(.horizontal,10).padding(.vertical,6)
                .background(.white.opacity(0.18),in:Capsule()).lineLimit(1).minimumScaleFactor(0.8)
            Text(row.name).font(.system(size:25,weight:.bold)).lineLimit(2).minimumScaleFactor(0.72)
            Label(row.time,systemImage:"clock").font(.headline).monospacedDigit()
            Label(row.place,systemImage:"mappin.and.ellipse").font(.subheadline).lineLimit(2)
        }.foregroundStyle(.white).padding(.trailing,69).padding(20).frame(maxWidth:.infinity,minHeight:178,alignment:.leading)
            .background(CampusSky()).clipShape(RoundedRectangle(cornerRadius:24,style:.continuous))
    }
}
