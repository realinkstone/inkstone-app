import InkstoneKit
import SwiftUI

// The app is Compose from edge to edge; this hands iOS the Kotlin screen, the links the app is opened with and what the reader asks of the window.
@main
struct InkstoneApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) var appDelegate
    // The reader asks for full screen; only SwiftUI can hide the status bar and the home indicator.
    @State private var readerFullScreen = false

    // Background tasks must be registered before launch finishes.
    init() {
        IosBackgroundWorkKt.prepareLaunch()
    }

    var body: some Scene {
        WindowGroup {
            ComposeScreen()
                .ignoresSafeArea()
                .statusBarHidden(readerFullScreen)
                .persistentSystemOverlays(readerFullScreen ? .hidden : .automatic)
                .onAppear { ReaderWindowKt.observeReaderFullScreen { on in readerFullScreen = on.boolValue } }
                .onOpenURL { url in MainViewControllerKt.openLink(text: url.absoluteString) }
        }
    }
}

// The reader's rotation lock: iOS asks the app delegate which ways the window may turn.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        UIInterfaceOrientationMask(rawValue: UInt(ReaderWindowKt.readerOrientations()))
    }
}

struct ComposeScreen: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
