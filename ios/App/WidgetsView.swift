import SwiftUI

struct WidgetsView: View {
    @EnvironmentObject private var store: CampusStore
    @State private var viewing = 0
    @State private var tomorrow = false
    @State private var reloaded = false
    var body: some View {
        let showing = store.demo || !store.stored.hasData
        let data = showing ? Overview.example : Overview(
            snapshot:WidgetSnapshot(plan:store.stored,official:store.officialView,now:store.now),
            date:store.now,week:viewing == 0 ? nil : viewing)
        Screen {
            HStack {
                Text("桌面小组件").font(.largeTitle.bold())
                Spacer()
                if !store.demo && store.stored.hasData && store.shared {
                    Button { store.publishWidgets(); reloaded = store.shared } label: {
                        Image(systemName:reloaded ? "checkmark" : "arrow.clockwise").roundAction("refresh",label:"刷新桌面课表")
                    }
                }
            }
            #if STANDALONE
            VStack(alignment:.leading,spacing:10) {
                Label("独立版  ·  预览",systemImage:"rectangle.on.rectangle").font(.headline)
                Text("此版本不含桌面扩展。可以导出课程到日历，或安装带共享组签名的完整版。")
                    .font(.subheadline).foregroundStyle(.secondary)
                ExportButton()
            }.card()
            #else
            if store.shared || store.preview {
                Text(showing ? "以下为示例。添加后会显示你保存的课表。" : reloaded ? "已请求桌面更新，最终刷新时间由系统安排。" : "课表变化后自动请求更新，已停课程会从个人课表组件中隐藏。")
                    .font(.subheadline).foregroundStyle(.secondary).lineSpacing(3)
            } else {
                Label("未检测到共享组。请核对主应用与小组件的 App Groups 签名。下方只作预览。",systemImage:"info.circle")
                    .font(.subheadline).foregroundStyle(.secondary).card()
            }
            #endif
            HStack(spacing:17) {
                NextTile(data:data).background(NextBackdrop()).frame(width:149,height:149)
                    .clipShape(RoundedRectangle(cornerRadius:25,style:.continuous))
                VStack(alignment:.leading,spacing:8) {
                    Text("下一节课").font(.headline)
                    Text("小号  ·  时间和地点").font(.subheadline).foregroundStyle(.secondary)
                    Text("点击直达当天日程").font(.caption).foregroundStyle(.secondary)
                }
            }
            SectionTitle("今日课表","中号  ·  可切换明天")
            let switchDay = Button { tomorrow.toggle() } label: {
                Image(systemName:tomorrow ? "chevron.backward" : "chevron.forward")
                    .font(.caption.bold()).frame(width:28,height:26)
                    .background(Color.campusBlue.opacity(0.10),in:Capsule())
            }.accessibilityLabel(tomorrow ? "查看今天" : "查看明天")
            TodayTile(data:data,showTomorrow:tomorrow,changeDay:AnyView(switchDay)).frame(height:158).background(Color.panel,in:RoundedRectangle(cornerRadius:24))
            SectionTitle("整周课表","大号  ·  可翻周")
            WeekTile(data:data) {
                HStack(spacing:10) {
                    if showing {
                        Image(systemName:"chevron.left")
                        Text("本周")
                        Image(systemName:"chevron.right")
                    } else {
                        Button { viewing = max(data.week - 1,1) } label: { Image(systemName:"chevron.left") }
                            .accessibilityLabel("上一周")
                        Button("本周") { viewing = 0 }
                        Button { viewing = min(data.week + 1,Campus.weekCount) } label: { Image(systemName:"chevron.right") }
                            .accessibilityLabel("下一周")
                    }
                }.font(.caption.bold()).foregroundStyle(Color.brand)
            }.frame(height:346).background(Color.panel,in:RoundedRectangle(cornerRadius:24))
            #if !STANDALONE
            VStack(alignment:.leading,spacing:9) {
                Label("添加到主屏幕",systemImage:"plus.square.dashed").font(.headline)
                Text("长按主屏幕空白处，进入编辑，选择添加小组件。搜索 ZoneNaN，滑动选择尺寸，轻点添加。")
                    .font(.subheadline).foregroundStyle(.secondary).lineSpacing(4)
            }.card()
            #endif
        }
    }
}
