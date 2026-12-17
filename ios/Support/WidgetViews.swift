import SwiftUI

struct NextTile: View {
    let data: Overview
    var body: some View {
        VStack(alignment:.leading,spacing:6) {
            Label(data.nextLabel,systemImage:"clock").font(.system(size:12,weight:.semibold))
                .lineLimit(1).minimumScaleFactor(0.75)
            Spacer(minLength:0)
            if let row = data.next {
                Text(Campus.clock(row.startMinute)).font(.system(size:34,weight:.bold,design:.rounded))
                    .monospacedDigit().lineLimit(1).minimumScaleFactor(0.72)
                Text(row.name).font(.system(size:16,weight:.bold)).lineLimit(2).minimumScaleFactor(0.76)
                Text(row.place).font(.system(size:12,weight:.medium)).lineLimit(1)
            } else {
                Text(data.available ? "暂无新课" : "先同步课表").font(.headline)
                Text("轻点打开日程").font(.caption2)
            }
        }.frame(maxWidth:.infinity,maxHeight:.infinity,alignment:.leading)
            .padding(15).foregroundStyle(.white)
    }
}

struct NextBackdrop: View {
    var body: some View {
        ZStack(alignment:.topTrailing) {
            LinearGradient(colors:[Color(campusHex:0x4D83FE), Color(campusHex:0x2F4AD1)],
                           startPoint:.topLeading,endPoint:.bottomTrailing)
            Circle().fill(.white.opacity(0.1)).frame(width:92,height:92).offset(x:21,y:-25)
            Image(systemName:"paperplane.fill").font(.title3).rotationEffect(.degrees(9))
                .foregroundStyle(.white.opacity(0.82)).padding(15)
        }.clipped()
    }
}

struct TodayTile: View {
    let data: Overview
    var showTomorrow = false
    var changeDay: AnyView?
    private var title: String { showTomorrow ? "明天" : "今天" }
    private var rows: [Course] { showTomorrow ? Array(data.tomorrow.prefix(3)) : data.visibleToday }
    private var count: Int { showTomorrow ? data.tomorrow.count : data.today.count }
    var body: some View {
        VStack(alignment:.leading,spacing:6) {
            HStack(spacing:5) {
                Text(Campus.title(showTomorrow ? Campus.plus(1,data.date) : data.date)).font(.system(size:15,weight:.bold))
                Spacer()
                Text(data.available ? "\(title) \(count) 节" : "ZoneNaN")
                    .font(.system(size:12,weight:.semibold)).foregroundStyle(Color.campusBlue)
                if data.available, let changeDay { changeDay }
            }
            if rows.isEmpty {
                Spacer(minLength:0)
                Label(data.available ? title + "没有安排" : "轻点同步学校课表",systemImage:"leaf")
                    .font(.system(size:15,weight:.medium)).foregroundStyle(.secondary)
                Spacer(minLength:0)
            } else {
                ForEach(rows) { row in
                    HStack(spacing:9) {
                        Text(Campus.clock(row.startMinute))
                            .font(.system(size:14,weight:.semibold,design:.rounded)).monospacedDigit()
                        Capsule().fill(Color.courseColors[row.tint]).frame(width:3,height:19)
                        Text(row.name).font(.system(size:14,weight:.semibold)).layoutPriority(1)
                        Spacer(minLength:1)
                        Text(row.place).font(.system(size:12)).foregroundStyle(.secondary)
                    }.lineLimit(1).minimumScaleFactor(0.77)
                        .frame(maxHeight:34).opacity(row.end <= data.date ? 0.48 : 1)
                }
                Spacer(minLength:0)
            }
        }.padding(.horizontal,16).padding(.vertical,13)
    }
}

struct WeekTile<Buttons: View>: View {
    let data: Overview
    let buttons: Buttons
    init(data: Overview, @ViewBuilder buttons: () -> Buttons) {
        self.data = data; self.buttons = buttons()
    }
    var body: some View {
        VStack(spacing:5) {
            HStack(spacing:7) {
                Text("第 \(data.week) 周").font(.system(size:17,weight:.bold))
                Text(data.official ? "学校原表" : "个人课表").font(.system(size:11)).foregroundStyle(.secondary)
                Spacer()
                buttons
            }.frame(height:29).padding(.horizontal,4)
            if !data.available {
                Label("轻点同步学校课表",systemImage:"calendar").foregroundStyle(.secondary)
                    .frame(maxWidth:.infinity,maxHeight:.infinity)
            } else {
                HStack(spacing:3) {
                    Text("节").frame(width:22)
                    ForEach(1...7,id:\.self) { d in
                        let today = Campus.week(data.date) == data.week && d == Campus.weekday(data.date)
                        Text(Campus.names[d-1]).foregroundStyle(today ? Color.campusBlue : Color.secondary)
                            .frame(maxWidth:.infinity)
                    }
                }.font(.system(size:11,weight:.semibold))
                ForEach(0..<6,id:\.self) { b in
                    HStack(spacing:3) {
                        Text("\(2*b+1)–\(2*b+2)").font(.system(size:8,weight:.medium))
                            .lineLimit(1).minimumScaleFactor(0.7).foregroundStyle(.secondary).frame(width:22)
                        ForEach(1...7,id:\.self) { d in
                            let list = data.currentWeek.filter { $0.day == d && $0.block == b }
                            if let row = list.first {
                                Text(row.name + (list.count > 1 ? "+" : ""))
                                    .font(.system(size:10,weight:.semibold)).lineLimit(3).minimumScaleFactor(0.75)
                                    .padding(.horizontal,2).frame(maxWidth:.infinity,maxHeight:.infinity)
                                    .background(Color.courseColors[row.tint].opacity(0.20),in:RoundedRectangle(cornerRadius:6))
                            } else {
                                RoundedRectangle(cornerRadius:6).fill(Color.secondary.opacity(0.06))
                                    .frame(maxWidth:.infinity,maxHeight:.infinity)
                            }
                        }
                    }.frame(maxHeight:.infinity)
                }
            }
        }.padding(12)
    }
}
