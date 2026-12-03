import SwiftUI

struct SettingsView: View {
    @Environment(\.dismiss) private var dismiss
    @AppStorage(AppSettings.defaultFilterKey) private var defaultFilter: ScanFilter = .enhance
    @AppStorage(AppSettings.autoCropImportsKey) private var autoCrop = true
    @AppStorage(AppSettings.appLockKey) private var appLock = false
    @State private var languages: [String] = []

    var body: some View {
        NavigationStack {
            Form {
                Section("Scanning") {
                    Picker("Default look", selection: $defaultFilter) {
                        ForEach(ScanFilter.allCases) { Text($0.title).tag($0) }
                    }
                    Toggle("Auto-crop imported photos", isOn: $autoCrop)
                }

                Section {
                    if languages.isEmpty {
                        Text("Checking…").foregroundStyle(.secondary)
                    } else {
                        Text(languages.map(displayName).joined(separator: ", "))
                            .font(.footnote)
                    }
                } header: {
                    Text("Text recognition languages on this iPhone")
                } footer: {
                    Text("Text is read by iOS on this device. The list depends on your iOS version.")
                }

                Section("Privacy") {
                    Toggle("Lock with Face ID", isOn: $appLock)
                    LabeledContent("Network access", value: "Never used")
                }

                Section("About") {
                    LabeledContent("Version", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "–")
                }
            }
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
            }
            .task {
                languages = await Task.detached { OCRService.supportedLanguages() }.value
            }
        }
    }

    private func displayName(_ code: String) -> String {
        Locale.current.localizedString(forIdentifier: code) ?? code
    }
}
