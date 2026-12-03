import SwiftUI

struct ExportView: View {
    enum Format: String, CaseIterable, Identifiable {
        case pdf, images, text
        var id: String { rawValue }

        var title: String {
            switch self {
            case .pdf: "Searchable PDF"
            case .images: "Images"
            case .text: "Text only"
            }
        }

        var detail: String {
            switch self {
            case .pdf: "Pages plus a hidden text layer you can search and copy"
            case .images: "One JPEG per page"
            case .text: "All recognized text, page by page"
            }
        }

        var badge: String {
            switch self {
            case .pdf: "PDF"
            case .images: "JPG"
            case .text: "TXT"
            }
        }
    }

    let document: ScanDocument
    @Environment(\.dismiss) private var dismiss
    @State private var format: Format = .pdf
    @State private var working = false
    @State private var shareItem: ShareItem?
    @State private var errorMessage: String?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(Format.allCases) { option in
                        Button {
                            format = option
                        } label: {
                            HStack(spacing: 12) {
                                Text(option.badge)
                                    .font(.caption.weight(.bold))
                                    .frame(width: 42, height: 42)
                                    .background(Color.accentColor.opacity(0.12), in: RoundedRectangle(cornerRadius: 10))
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(option.title).font(.body.weight(.semibold))
                                    Text(option.detail).font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer()
                                Image(systemName: format == option ? "largecircle.fill.circle" : "circle")
                                    .foregroundStyle(format == option ? Color.accentColor : .secondary)
                            }
                            .foregroundStyle(.primary)
                        }
                        .accessibilityAddTraits(format == option ? .isSelected : [])
                    }
                } footer: {
                    Text("\(document.pages.count) pages · no watermark")
                }
            }
            .navigationTitle("Export")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
            .safeAreaInset(edge: .bottom) {
                Button {
                    Task { await export() }
                } label: {
                    Label("Share \(format.title.lowercased())", systemImage: "square.and.arrow.up")
                        .font(.headline)
                        .frame(maxWidth: .infinity, minHeight: 52)
                }
                .buttonStyle(.borderedProminent)
                .padding()
                .disabled(working)
            }
            .overlay { if working { WorkingOverlay(text: "Preparing…") } }
            .sheet(item: $shareItem) { ShareSheet(items: $0.items) }
            .alert("Export failed", isPresented: Binding(get: { errorMessage != nil }, set: { if !$0 { errorMessage = nil } })) {
                Button("OK", role: .cancel) {}
            } message: {
                Text(errorMessage ?? "")
            }
        }
    }

    private func export() async {
        working = true
        defer { working = false }

        let title = document.title
        let pages = document.orderedPages
        let inputs = pages.map { PDFExporter.PageInput(id: $0.uuid, lines: $0.ocrLines) }
        let ids = pages.map(\.uuid)
        let text = document.allText
        let format = format

        do {
            let urls: [URL] = try await Task.detached(priority: .userInitiated) {
                switch format {
                case .pdf: return [try PDFExporter.makePDF(title: title, pages: inputs)]
                case .images: return try PDFExporter.imageFiles(title: title, pageIDs: ids)
                case .text: return [try PDFExporter.textFile(title: title, text: text)]
                }
            }.value
            shareItem = ShareItem(items: urls)
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
