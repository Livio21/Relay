import RelayShared
import SwiftUI

@main
struct RelayLauncher: App {
    private static let relay = PhoneRelay { RelaySound() }
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            RelayScreen(controller: Self.relay.screen).ignoresSafeArea()
        }
        .onChange(of: phase) { now in
            switch now {
            case .active: Self.relay.cameToFront()
            case .background: Self.relay.wentToBack()
            default: break
            }
        }
    }
}

/// Everything on it is drawn by the screens Relay shares with Android and the Mac.
private struct RelayScreen: UIViewControllerRepresentable {
    let controller: UIViewController

    func makeUIViewController(context: Context) -> UIViewController { controller }
    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
