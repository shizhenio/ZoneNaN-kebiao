import SwiftUI

extension Color {
    init(campusHex value: UInt32) {
        self.init(red: Double((value >> 16) & 255)/255, green: Double((value >> 8) & 255)/255, blue: Double(value & 255)/255)
    }
    static let campusBlue = Color(campusHex: 0x3462E4)
    static let courseColors: [Color] = [0x3763DC,0x008D87,0x8C52CA,0xBD612A,0x2184B7,0xC33D76,0x62862E].map { Color(campusHex: $0) }
}

struct CampusSky: View {
    var night = false
    var body: some View {
        ZStack {
            LinearGradient(colors: night ? [Color(campusHex:0x212F82),Color(campusHex:0x4457C6),Color(campusHex:0x858AEF)]
                : [Color(campusHex:0x194ACB),Color(campusHex:0x3669F0),Color(campusHex:0x75B8FD)],
                startPoint: .bottomLeading, endPoint: .topTrailing)
            Canvas { context, size in
                let s = min(size.width / 300, size.height / 153)
                context.translateBy(x: size.width - 162*s, y: size.height - 153*s)
                context.scaleBy(x: s, y: s)
                func ball(_ x: CGFloat,_ y: CGFloat,_ r: CGFloat,_ color: Color) {
                    context.fill(Path(ellipseIn: CGRect(x: x-r, y: y-r, width: 2*r, height: 2*r)), with: .color(color))
                }
                func block(_ x: CGFloat,_ y: CGFloat,_ w: CGFloat,_ h: CGFloat,_ color: Color) {
                    context.fill(Path(CGRect(x:x,y:y,width:w,height:h)), with: .color(color))
                }
                func shape(_ points: [CGPoint],_ color: Color) {
                    var path = Path()
                    path.addLines(points); path.closeSubpath()
                    context.fill(path, with: .color(color))
                }
                let warm = Color(campusHex: 0xFFE5A4)
                let ink = Color(campusHex: night ? 0x192C76 : 0x284FAA)
                ball(122,64,45,.white.opacity(0.08)); ball(122,64,35,.white.opacity(0.12)); ball(122,64,24,warm)
                if night {
                    ball(132,56,21,Color(campusHex:0x666FE0))
                    for (x,y) in [(25,77),(84,40),(60,18),(115,10),(154,37),(55,96)] {
                        ball(CGFloat(x),CGFloat(y),1.4,.white.opacity(0.87))
                    }
                } else {
                    var trail = Path()
                    trail.move(to: CGPoint(x:-32,y:76))
                    trail.addCurve(to: CGPoint(x:50,y:49), control1: CGPoint(x:28,y:82), control2: CGPoint(x:57,y:37))
                    trail.addCurve(to: CGPoint(x:67,y:40), control1: CGPoint(x:35,y:67), control2: CGPoint(x:59,y:61))
                    context.stroke(trail, with:.color(.white.opacity(0.72)),style:StrokeStyle(lineWidth:1.3,dash:[3,4]))
                    shape([.init(x:38,y:32),.init(x:90,y:16),.init(x:74,y:50),.init(x:62,y:36),.init(x:60,y:48),.init(x:57,y:35)],.white)
                    shape([.init(x:57,y:35),.init(x:90,y:16),.init(x:62,y:36),.init(x:60,y:48)],Color(campusHex:0xAAC7FF))
                }
                let ridge = Color(campusHex: night ? 0x384AAB : 0x5B96EC)
                shape([.init(x:-30,y:153),.init(x:17,y:113),.init(x:40,y:121),.init(x:65,y:96),.init(x:105,y:119),.init(x:139,y:92),.init(x:180,y:109),.init(x:180,y:153)],ridge)
                for idx in 0..<6 {
                    let x = CGFloat(21+idx*26), h = CGFloat([26,38,27,30,41,35][idx])
                    block(x,153-h,23,h,ink.opacity(0.80))
                    for column in 0...2 {
                        for level in 0...2 {
                            let lit = (idx+column+level) % 3 == 0
                            block(x+4+CGFloat(column)*6,158-h+CGFloat(level)*7,3,4,night && lit ? warm : .white.opacity(0.27))
                        }
                    }
                }
                let face = Color(campusHex: night ? 0x5365CA : 0xEEF5FF)
                block(81,91,31,62,face)
                block(112,91,8,62,Color(campusHex: night ? 0x293D97 : 0xAAC7F6))
                shape([.init(x:76,y:93),.init(x:98,y:65),.init(x:124,y:93)],ink)
                block(97,60,1.7,9,ink); ball(97.8,60,2.2,warm)
                ball(96.5,104,8.6,ink); ball(96.5,104,7,.white)
                var hands = Path()
                hands.addLines([.init(x:96.5,y:99.6),.init(x:96.5,y:104),.init(x:99.6,y:106)])
                context.stroke(hands,with:.color(ink),lineWidth:1.4)
                block(65,121,64,32,face)
                shape([.init(x:60,y:121),.init(x:96,y:112),.init(x:134,y:121)],ink)
                for i in 0..<8 { block(CGFloat(69+i*8),125,3.6,28,ink.opacity(0.68)) }
                for (idx,x) in [15,31,45,55,129,147,162].enumerated() {
                    let y = CGFloat(idx % 2 == 0 ? 128 : 115)
                    let shade = Color(campusHex: night ? (idx%2 == 1 ? 0x192B70 : 0x253C94) : (idx%2 == 1 ? 0x1F9AAE : 0x40C4B8))
                    context.fill(Path(ellipseIn: CGRect(x:CGFloat(x-9),y:y,width:22,height:50)),with:.color(shade))
                    block(CGFloat(x),y+13,1.5,31,ink.opacity(0.6))
                }
            }.accessibilityHidden(true)
            LinearGradient(stops: [.init(color:night ? Color(campusHex:0x243389) : Color(campusHex:0x2958DC), location:0),
                                   .init(color:night ? Color(campusHex:0x3347B6).opacity(0.90) : Color(campusHex:0x3365EA).opacity(0.92),location:0.40),
                                   .init(color:.clear,location:0.8)], startPoint:.leading,endPoint:.trailing)
        }.clipped()
    }
}
