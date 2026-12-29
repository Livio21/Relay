import XCTest

/// Run by .github/workflows/ios-app.yml, which puts one song into Relay's folder first and reads afterwards how far it played.
final class RelayTests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testPlaysOnInTheBackground() {
        let app = XCUIApplication()
        app.launch()
        picture("1 opened")
        tap("Open the library", in: app)
        sleep(2)
        picture("2 library")
        tap("Show tracks", in: app)
        sleep(2)
        tap("Play Hello from an iPhone", in: app)
        sleep(4)
        picture("3 playing")
        XCUIDevice.shared.press(.home)
        // The workflow asks for more seconds of music than the app could play before this.
        sleep(30)
        app.activate()
        sleep(3)
        picture("4 back again")
    }

    private func tap(_ label: String, in app: XCUIApplication) {
        let thing = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", label)).firstMatch
        if thing.waitForExistence(timeout: 60) { return thing.tap() }
        let labels = app.descendants(matching: .any).allElementsBoundByIndex.map(\.label).filter { !$0.isEmpty }
        XCTFail("No '\(label)' on the screen, only: " + labels.joined(separator: " | "))
    }

    private func picture(_ name: String) {
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }
}
