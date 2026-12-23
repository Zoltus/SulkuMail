import SwiftUI
import Shared

@main
struct iOSApp: App {
    init() {
        MailCheckKt.startMailCheck()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}