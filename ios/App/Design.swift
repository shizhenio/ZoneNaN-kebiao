import SwiftUI

extension Color {
    static let canvas = Color(uiColor: UIColor { t in
        t.userInterfaceStyle == .dark ? UIColor(red:0.055, green:0.078, blue:0.133, alpha:1) :
            UIColor(red:0.953, green:0.966, blue:0.995, alpha:1)
    })
    static let panel = Color(uiColor:.secondarySystemGroupedBackground)
    static let ink = Color(uiColor: UIColor { t in
        t.userInterfaceStyle == .dark ? .white : UIColor(red:0.086, green:0.156, blue:0.27, alpha:1)
    })
    static let brand = Color(uiColor: UIColor { t in
        t.userInterfaceStyle == .dark ? UIColor(red:0.55, green:0.72, blue:1, alpha:1) :
            UIColor(red:0.19,green:0.36,blue:0.86,alpha:1)
    })
}

extension View {
    func card(_ padding: CGFloat = 17) -> some View {
        self.padding(padding)
            .frame(maxWidth:.infinity, alignment:.leading)
            .background(Color.panel,in:RoundedRectangle(cornerRadius:22,style:.continuous))
    }

    func roundAction(_ image: String, label: String) -> some View {
        self.frame(width:41,height:41)
            .background(Color.panel, in:Circle())
            .foregroundStyle(Color.ink)
            .accessibilityLabel(label)
    }
}

struct PrimaryButton: ButtonStyle {
    var white = false
    @Environment(\.isEnabled) private var enabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.headline).lineLimit(2).minimumScaleFactor(0.82)
            .frame(maxWidth:.infinity,minHeight:50)
            .foregroundStyle(white ? Color.campusBlue : Color.white)
            .background(white ? Color.white : Color.campusBlue,in:RoundedRectangle(cornerRadius:16,style:.continuous))
            .opacity(!enabled ? 0.45 : configuration.isPressed ? 0.75 : 1)
    }
}

struct Screen<Content: View>: View {
    @EnvironmentObject private var store: CampusStore
    let compact: Bool
    let content: Content
    init(compact: Bool = false, @ViewBuilder content: () -> Content) {
        self.compact = compact
        self.content = content()
    }
    var body: some View {
        ScrollView {
            VStack(alignment:.leading, spacing: compact ? 12 : 19) {
                if store.demo {
                    HStack {
                        Label("示例课表", systemImage:"eye").font(.caption.bold())
                        Spacer()
                        Button("退出示例") { store.sample(false) }.font(.caption.bold())
                    }
                    .foregroundStyle(Color.brand)
                    .padding(.horizontal,13).padding(.vertical,9)
                    .background(Color.brand.opacity(0.09),in:Capsule())
                }
                if store.refreshing {
                    HStack(spacing:8) {
                        ProgressView().controlSize(.small)
                        Text("正在检查课表变化").font(.caption)
                        Spacer()
                        Button("取消") { store.refreshing = false; store.activity = "本次检查已取消" }.font(.caption)
                    }.foregroundStyle(.secondary)
                }
                content
            }.padding(.horizontal,compact ? 10 : 18).padding(.top,12).padding(.bottom,28)
                .frame(maxWidth:680,alignment:.leading)
        }
        .scrollIndicators(.hidden)
        .background(Color.canvas.ignoresSafeArea())
        .foregroundStyle(Color.ink)
    }
}

struct SectionTitle: View {
    let title: String
    var detail: String = ""
    init(_ title: String, _ detail: String = "") { self.title = title; self.detail = detail }
    var body: some View {
        HStack(alignment:.firstTextBaseline) {
            Text(title).font(.title3.bold())
            if !detail.isEmpty { Text(detail).font(.subheadline).foregroundStyle(.secondary) }
        }
    }
}

struct ModeChoice: View {
    @EnvironmentObject private var store: CampusStore
    var body: some View {
        if store.stored.linked && !store.demo {
            Menu {
                Button("个人课表",systemImage:!store.officialView ? "checkmark" : "person") { store.switchView(false) }
                Button("学校原表",systemImage:store.officialView ? "checkmark" : "building.columns") { store.switchView(true) }
            } label: {
                HStack(spacing:5) {
                    Text(store.officialView ? "学校原表" : "个人课表")
                    Image(systemName:"chevron.down").font(.caption2)
                }.font(.subheadline.bold()).foregroundStyle(Color.brand).padding(.horizontal,11).padding(.vertical,7)
                    .background(Color.brand.opacity(0.09),in:Capsule())
            }
        }
    }
}

struct CourseRow: View {
    let row: Course
    var stopped = false
    var showDay = false
    @EnvironmentObject var store: CampusStore
    var body: some View {
        HStack(spacing:13) {
            VStack(alignment:.leading,spacing:5) {
                Text(showDay ? Campus.short(row.date) : Campus.clock(row.startMinute))
                    .font(.system(.body,design:.rounded,weight:.semibold))
                Text(Campus.clock(row.startMinute + (showDay ? 0 : 100)))
                    .font(.caption).foregroundStyle(.secondary)
            }.monospacedDigit().frame(width:53,alignment:.leading)
            Capsule().fill(stopped ? Color.gray : Color.courseColors[row.tint]).frame(width:4,height:42)
            VStack(alignment:.leading,spacing:6) {
                Text(row.name).font(.headline).strikethrough(stopped).lineLimit(2)
                Label(row.place,systemImage:"mappin.and.ellipse").font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer(minLength:0)
            if stopped { Text("停课").font(.caption.bold()).foregroundStyle(.secondary) }
            else if row.start <= store.now && row.end > store.now {
                Text("上课中").font(.caption.bold()).foregroundStyle(Color.teal)
            } else { Image(systemName:"chevron.right").font(.caption).foregroundStyle(.tertiary) }
        }
        .opacity(stopped || (row.end <= store.now && !showDay) ? 0.62 : 1)
        .contentShape(Rectangle())
        .accessibilityElement(children:.combine)
    }
}

struct MenuLine: View {
    let icon: String
    let text: String
    var detail: String = ""
    var destructive = false
    var body: some View {
        HStack(spacing:12) {
            Image(systemName:icon).frame(width:23).foregroundStyle(destructive ? Color.red : Color.brand)
            Text(text).font(.body).foregroundStyle(destructive ? Color.red : Color.ink)
            Spacer(minLength:0)
            if !detail.isEmpty { Text(detail).font(.footnote.weight(.medium)).foregroundStyle(.secondary) }
            Image(systemName:"chevron.right").font(.caption).foregroundStyle(.tertiary)
        }.contentShape(Rectangle()).frame(minHeight:38)
    }
}
