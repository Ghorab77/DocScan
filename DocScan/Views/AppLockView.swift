import SwiftUI
import LocalAuthentication

/// Covers the app with a Face ID / passcode prompt when the lock is on.
struct AppLockModifier: ViewModifier {
    @AppStorage(AppSettings.appLockKey) private var appLock = false
    @Environment(\.scenePhase) private var scenePhase
    @State private var unlocked = false

    func body(content: Content) -> some View {
        content
            .overlay {
                if appLock && !unlocked {
                    ZStack {
                        Rectangle().fill(.background).ignoresSafeArea()
                        VStack(spacing: 16) {
                            Image(systemName: "lock.fill").font(.system(size: 44))
                            Text("DocScan is locked").font(.title3.weight(.semibold))
                            Button("Unlock") { authenticate() }
                                .buttonStyle(.borderedProminent)
                        }
                    }
                    .onAppear { authenticate() }
                }
            }
            .onChange(of: scenePhase) { _, phase in
                if phase == .background { unlocked = false }
            }
    }

    private func authenticate() {
        let context = LAContext()
        var error: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &error) else {
            unlocked = true // no passcode set on the device; nothing to check against
            return
        }
        context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: "Unlock your documents") { success, _ in
            DispatchQueue.main.async { if success { unlocked = true } }
        }
    }
}

extension View {
    func appLock() -> some View { modifier(AppLockModifier()) }
}
