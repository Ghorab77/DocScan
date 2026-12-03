import SwiftUI

struct PageViewerView: View {
    let document: ScanDocument
    @State private var selection: Int
    @State private var cropping: ScanPage?
    @State private var showText = false
    @State private var working = false
    @Environment(\.dismiss) private var dismiss

    init(document: ScanDocument, startIndex: Int) {
        self.document = document
        _selection = State(initialValue: startIndex)
    }

    private var pages: [ScanPage] { document.orderedPages }
    private var current: ScanPage? {
        pages.indices.contains(selection) ? pages[selection] : pages.last
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                TabView(selection: $selection) {
                    ForEach(Array(pages.enumerated()), id: \.element.uuid) { index, page in
                        PageImageView(page: page)
                            .shadow(color: .black.opacity(0.5), radius: 20, y: 10)
                            .padding(24)
                            .tag(index)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .never))

                if let current {
                    filterStrip(for: current)
                }
            }
            .background(Color(white: 0.09).ignoresSafeArea())
            .navigationTitle(pages.isEmpty ? "" : "Page \(selection + 1) of \(pages.count)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(.visible, for: .navigationBar, .bottomBar)
            .toolbarColorScheme(.dark, for: .navigationBar, .bottomBar)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
                ToolbarItemGroup(placement: .bottomBar) {
                    Button { if let current { cropping = current } } label: { Label("Crop", systemImage: "crop") }
                    Spacer()
                    Button { rotate(by: -1) } label: { Label("Rotate left", systemImage: "rotate.left") }
                    Spacer()
                    Button { rotate(by: 1) } label: { Label("Rotate right", systemImage: "rotate.right") }
                    Spacer()
                    Button { showText = true } label: { Label("Text", systemImage: "text.viewfinder") }
                    Spacer()
                    Button(role: .destructive) {
                        if let current { PageService.delete(current) }
                    } label: { Label("Delete", systemImage: "trash") }
                }
            }
            .overlay { if working { ProgressView().controlSize(.large).tint(.white) } }
            .sheet(item: $cropping) { CropEditorView(page: $0) }
            .sheet(isPresented: $showText) {
                if let current { PageTextView(page: current) }
            }
            .onChange(of: pages.count) { _, count in
                if count == 0 { dismiss() } else { selection = min(selection, count - 1) }
            }
        }
        .preferredColorScheme(.dark)
    }

    private func filterStrip(for page: ScanPage) -> some View {
        HStack(spacing: 12) {
            ForEach(ScanFilter.allCases) { filter in
                Button {
                    Task {
                        working = true
                        await PageService.setFilter(filter, for: page)
                        working = false
                    }
                } label: {
                    VStack(spacing: 6) {
                        Image(systemName: filter.systemImage)
                            .font(.title3)
                            .frame(width: 58, height: 48)
                            .background(Color.white.opacity(page.filter == filter ? 0.18 : 0.06),
                                        in: RoundedRectangle(cornerRadius: 10))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10)
                                    .stroke(page.filter == filter ? Color.accentColor : .clear, lineWidth: 2)
                            )
                        Text(filter.title)
                            .font(.caption.weight(page.filter == filter ? .bold : .regular))
                    }
                    .foregroundStyle(.white)
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(page.filter == filter ? .isSelected : [])
            }
        }
        .padding(.vertical, 12)
    }

    private func rotate(by turns: Int) {
        guard let current else { return }
        Task {
            working = true
            await PageService.rotate(current, by: turns)
            working = false
        }
    }
}

struct PageTextView: View {
    let page: ScanPage
    @State private var reading = false
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                Text(page.ocrText.isEmpty ? "No text recognized on this page." : page.ocrText)
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding()
            }
            .overlay { if reading { ProgressView() } }
            .navigationTitle("Page text")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
                ToolbarItem(placement: .primaryAction) {
                    Button("Copy") { UIPasteboard.general.string = page.ocrText }
                        .disabled(page.ocrText.isEmpty)
                }
                ToolbarItem(placement: .bottomBar) {
                    Button("Read text again") {
                        Task {
                            reading = true
                            await PageService.recognizeText(page)
                            reading = false
                        }
                    }
                }
            }
        }
    }
}
