#if targetEnvironment(simulator)
import XCTest

@MainActor
final class TimetableUITests: XCTestCase {
    private func freshApp() -> XCUIApplication {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchEnvironment["ZONENAN_UI_SUITE"] = UUID().uuidString
        app.launchArguments = ["-AppleLanguages", "(zh-Hans)", "-AppleLocale", "zh_CN"]
        app.launch()
        return app
    }

    private func tap(_ element: XCUIElement, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(element.waitForExistence(timeout:15), "Missing \(element)", file:file, line:line)
        element.tap()
    }

    func testOfflineCourseAndPersistence() {
        let app = freshApp()
        tap(app.buttons["welcome-add"])
        let name = app.textFields["course-name"]
        tap(name)
        name.typeText("525")
        let room = app.textFields["course-room"]
        tap(room)
        room.typeText("302")
        tap(app.buttons["save-course"])
        tap(app.buttons["agenda-course"].firstMatch)
        XCTAssertTrue(app.staticTexts["525"].waitForExistence(timeout:8))
        tap(app.buttons["course-pause"])
        XCTAssertTrue(app.buttons["agenda-course"].firstMatch.waitForExistence(timeout:10))
        app.terminate()
        app.launch()
        tap(app.buttons["agenda-course"].firstMatch)
        tap(app.buttons["course-resume"])
        tap(app.buttons["agenda-course"].firstMatch)
        XCTAssertTrue(app.buttons["course-pause"].waitForExistence(timeout:8))
        tap(app.buttons["details-done"])
    }

    func testSampleWeekAndCheckInDefaults() {
        let app = freshApp()
        tap(app.buttons["welcome-sample"])
        tap(app.tabBars.buttons["周课表"])
        tap(app.buttons["week-select"])
        tap(app.buttons["week-3"])
        tap(app.buttons["week-next"])
        XCTAssertTrue(app.buttons["week-select"].label.contains("4"))
        tap(app.buttons["week-previous"])
        XCTAssertTrue(app.buttons["week-select"].label.contains("3"))
        tap(app.buttons["退出示例"])
        tap(app.tabBars.buttons["打卡"])
        tap(app.buttons["duty-settings"])
        let setting = app.switches["duty-auto"].firstMatch
        XCTAssertTrue(setting.waitForExistence(timeout:10))
        XCTAssertEqual(setting.value as? String, "0")
        XCTAssertEqual(app.switches["duty-reminder"].firstMatch.value as? String, "0")
    }
}
#endif
