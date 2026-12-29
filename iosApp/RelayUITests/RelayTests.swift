import XCTest

/// Run by .github/workflows/ios-app.yml, which puts one song into Relay's folder first and reads afterwards how far it played.
final class RelayTests: XCTestCase {
    func testPlaysOnInTheBackground() {
        let app = XCUIApplication()
        app.launch()
        let song = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'Play Hello from an iPhone'")).firstMatch
        XCTAssertTrue(song.waitForExistence(timeout: 60), app.debugDescription)
        picture("1 library")
        song.tap()
        sleep(4)
        picture("2 playing")
        XCUIDevice.shared.press(.home)
        // The workflow asks for more seconds of music than the app could play before this.
        sleep(30)
        app.activate()
        sleep(3)
        picture("3 back again")
    }

    private func picture(_ name: String) {
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }
}
