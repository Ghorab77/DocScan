import SwiftUI
import SwiftData

@main
struct DocScanApp: App {
    var body: some Scene {
        WindowGroup {
            LibraryView()
                .appLock()
        }
        .modelContainer(for: [ScanDocument.self, ScanPage.self])
    }
}
