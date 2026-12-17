import SwiftUI

struct WeekView: View {
    @EnvironmentObject private var store: CampusStore

    private func move(_ distance: Int) {
        let w = store.week + distance
        guard (1...Campus.weekCount).contains(w) else { return }
        withAnimation(.easeOut(duration:0.2)) {
            store.selected = Campus.day(week:w,weekday:Campus.weekday(store.selected))
        }
    }

    var body: some View {
        let w = store.week
        let rows = store.plan.courses(official:store.officialView).filter { $0.week == w }
        Screen(compact:true) {
            HStack(spacing:8) {
                Button { store.panel = .chooseWeek } label: {
                    HStack(spacing:6) {
                        Text("第 \(w) 周").font(.system(size:27,weight:.bold))
                        Image(systemName:"chevron.down").font(.caption.bold())
                    }.foregroundStyle(Color.ink)
                }.accessibilityIdentifier("week-select")
                Spacer(minLength:2)
                if store.plan.hasData {
                    Button { store.panel = .search } label: {
                        Image(systemName:"magnifyingglass").roundAction("search",label:"搜索课程")
                    }
                }
                if !store.demo && !store.officialView && !store.readError {
                    Button { store.panel = .add } label: {
                        Image(systemName:"plus").roundAction("add",label:"添加课程")
                    }
                }
                Button { move(-1) } label: {
                    Image(systemName:"chevron.left").roundAction("prev",label:"上一周")
                }.accessibilityIdentifier("week-previous").disabled(w == 1).opacity(w == 1 ? 0.3 : 1)
                Button { move(1) } label: {
                    Image(systemName:"chevron.right").roundAction("next",label:"下一周")
                }.accessibilityIdentifier("week-next").disabled(w == Campus.weekCount).opacity(w == Campus.weekCount ? 0.3 : 1)
            }.padding(.horizontal,5)
            HStack(spacing:9) {
                Text("\(Campus.short(Campus.day(week:w))) – \(Campus.short(Campus.day(week:w,weekday:7)))")
                    .font(.subheadline.weight(.medium)).foregroundStyle(.secondary)
                Text("\(rows.count) 节课").font(.caption).foregroundStyle(.secondary)
                Spacer(minLength:2)
                ModeChoice()
                if w != Campus.week(store.now), Campus.inTerm(store.now) {
                    Button("回本周") { store.selected = store.now }.font(.subheadline.bold())
                        .foregroundStyle(Color.brand)
                }
            }.padding(.horizontal,5)
            weekTable(w,rows)
            if !store.plan.hasData && !store.readError {
                Button("登录学校，获取课表") { store.beginSync(.all) }.buttonStyle(PrimaryButton())
                Button("预览示例课表") { store.sample(true); store.tab = .week }.frame(maxWidth:.infinity)
            } else {
                HStack {
                    Text("左右滑动换周，轻点日期看日程").foregroundStyle(.secondary)
                    Spacer()
                    if store.stored.linked && !store.demo {
                        Button("更新本周") { store.beginSync(.week(w)) }.foregroundStyle(Color.brand)
                    }
                }.font(.footnote).padding(.horizontal,6)
            }
        }
        .simultaneousGesture(DragGesture(minimumDistance:44).onEnded { drag in
            guard abs(drag.translation.width) > abs(drag.translation.height) * 1.5 else { return }
            move(drag.translation.width < 0 ? 1 : -1)
        })
    }

    private func weekTable(_ week: Int, _ rows: [Course]) -> some View {
        VStack(spacing:4) {
            HStack(spacing:3) {
                Image(systemName:"clock").font(.footnote).foregroundStyle(.secondary).frame(width:32)
                ForEach(1...7,id:\.self) { d in
                    let day = Campus.day(week:week,weekday:d)
                    let current = Campus.iso(store.now) == Campus.iso(day)
                    Button { store.selected = day; store.tab = .agenda } label: {
                        VStack(spacing:4) {
                            Text(Campus.names[d-1]).font(.caption)
                            Text("\(Campus.calendar.component(.day,from:day))").font(.subheadline.bold())
                        }.foregroundStyle(current ? .white : Color.ink)
                            .frame(maxWidth:.infinity).padding(.vertical,6)
                            .background(current ? Color.campusBlue : Color.clear, in:RoundedRectangle(cornerRadius:12))
                    }.accessibilityLabel(Campus.title(day))
                }
            }
            ForEach(0..<Campus.starts.count,id:\.self) { block in
                HStack(spacing:3) {
                    VStack(spacing:5) {
                        Text("\(block*2+1)–\(block*2+2)").font(.system(size:11,weight:.bold))
                            .lineLimit(1).minimumScaleFactor(0.78)
                        Text(Campus.clock(Campus.starts[block]))
                        Text(Campus.clock(Campus.starts[block]+100))
                    }.font(.system(size:10,design:.rounded)).monospacedDigit()
                        .foregroundStyle(.secondary).frame(width:32)
                    ForEach(1...7,id:\.self) { d in
                        tile(rows.filter { $0.day == d && $0.block == block })
                    }
                }.frame(height:81)
                if block == 1 || block == 3 {
                    Capsule().fill(Color.secondary.opacity(0.12)).frame(height:1).padding(.vertical,2)
                }
            }
        }.padding(5).background(Color.panel,in:RoundedRectangle(cornerRadius:20))
    }
    @ViewBuilder private func tile(_ rows: [Course]) -> some View {
        if let row = rows.first {
            let off = !store.officialView && store.plan.stopped.contains(row.id)
            let color = off ? Color.gray : Color.courseColors[row.tint]
            Button { store.panel = rows.count > 1 ? .matching(rows) : .course(row) } label: {
                VStack(alignment:.leading,spacing:3) {
                    Text(row.name).font(.system(size:11.5,weight:.bold)).strikethrough(off).lineLimit(3)
                    Text(rows.count > 1 ? "共 \(rows.count) 门" : off ? "停课" : row.room)
                        .font(.system(size:10,weight:.medium)).lineLimit(2)
                }.minimumScaleFactor(0.82).padding(.horizontal,3).padding(.vertical,5)
                    .frame(maxWidth:.infinity,maxHeight:.infinity,alignment:.topLeading)
                    .foregroundStyle(Color.ink).background(color.opacity(0.2),in:RoundedRectangle(cornerRadius:8))
                    .overlay(alignment:.topLeading) { Capsule().fill(color).frame(width:13,height:2).padding(.leading,4) }
            }.buttonStyle(.plain).accessibilityLabel("\(row.sections) \(row.name) \(row.place)，共 \(rows.count) 门")
        } else {
            RoundedRectangle(cornerRadius:8).fill(Color.secondary.opacity(0.055)).frame(maxWidth:.infinity)
        }
    }
}

struct WeekPicker: View {
    @EnvironmentObject private var store: CampusStore
    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVGrid(columns:[GridItem(.adaptive(minimum:92),spacing:10)],spacing:10) {
                    ForEach(1...Campus.weekCount,id:\.self) { w in
                        let highlighted = w == store.week
                        Button {
                            store.selected = Campus.day(week:w,weekday:Campus.weekday(store.selected))
                            store.panel = nil
                        } label: {
                            VStack(spacing:8) {
                                Text("第 \(w) 周").font(.headline)
                                Text(Campus.week(store.now) == w ? "本周" : Campus.short(Campus.day(week:w)) + " 起")
                                    .font(.caption)
                            }.padding(.vertical,14).frame(maxWidth:.infinity)
                                .foregroundStyle(highlighted ? .white : Color.ink)
                                .background(highlighted ? Color.campusBlue : Color.panel,in:RoundedRectangle(cornerRadius:16))
                        }.accessibilityIdentifier("week-\(w)")
                    }
                }.padding()
            }.background(Color.canvas).navigationTitle("选择教学周").navigationBarTitleDisplayMode(.inline)
                .toolbar { Button("完成") { store.panel = nil } }
        }
    }
}
