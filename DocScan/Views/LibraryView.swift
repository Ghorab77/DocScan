import SwiftUI
import SwiftData
import PhotosUI

struct LibraryView: View {
    @Environment(\.modelContext) private var context
    @Query(sort: \ScanDocument.updatedAt, order: .reverse) private var documents: [ScanDocument]

    @State private var path: [ScanDocument] = []
    @State private var search = ""
    @State private var showScanner = false
    @State private var showScannerUnavailable = false
    @State private var photoItems: [PhotosPickerItem] = []
    @State private var working = false
    @State private var showSettings = false
    @State private var renaming: ScanDocument?
    @State private var renameText = ""
    @State private var deleting: ScanDocument?

    private var filtered: [ScanDocument] {
        let query = search.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else { return documents }
        return documents.filter { document in
            document.title.localizedCaseInsensitiveContains(query)
                || document.pages.contains { $0.ocrText.localizedCaseInsensitiveContains(query) }
        }
    }

    var body: some View {
        NavigationStack(path: $path) {
            content
                .navigationTitle("Documents")
                .searchable(text: $search, prompt: "Search titles and text")
                .navigationDestination(for: ScanDocument.self) { DocumentDetailView(document: $0) }
                .toolbar {
                    ToolbarItem(placement: .topBarLeading) {
                        Button { showSettings = true } label: { Image(systemName: "gearshape") }
                    }
                    ToolbarItem(placement: .topBarTrailing) {
                        PhotosPicker(selection: $photoItems, matching: .images) {
                            Image(systemName: "photo.on.rectangle")
                        }
                    }
                }
                .safeAreaInset(edge: .bottom) { scanButton }
        }
        .overlay { if working { WorkingOverlay(text: "Processing pages…") } }
        .fullScreenCover(isPresented: $showScanner) {
            DocumentScannerView { images in
                showScanner = false
                Task { await createDocument(from: images, detectEdges: false) }
            } onCancel: {
                showScanner = false
            }
            .ignoresSafeArea()
        }
        .sheet(isPresented: $showSettings) { SettingsView() }
        .onChange(of: photoItems) { _, items in
            guard !items.isEmpty else { return }
            Task {
                working = true
                let images = await PhotoImport.images(from: items)
                photoItems = []
                working = false
                await createDocument(from: images, detectEdges: AppSettings.autoCropImports)
            }
        }
        .alert("Camera scanning isn't available on this device.", isPresented: $showScannerUnavailable) {
            Button("OK", role: .cancel) {}
        }
        .alert("Rename", isPresented: Binding(get: { renaming != nil }, set: { if !$0 { renaming = nil } })) {
            TextField("Title", text: $renameText)
            Button("Save") {
                let title = renameText.trimmingCharacters(in: .whitespacesAndNewlines)
                if let renaming, !title.isEmpty {
                    renaming.title = title
                    renaming.updatedAt = .now
                }
                renaming = nil
            }
            Button("Cancel", role: .cancel) { renaming = nil }
        }
        .confirmationDialog(
            "Delete this document?",
            isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }),
            titleVisibility: .visible
        ) {
            Button("Delete", role: .destructive) {
                if let deleting { PageService.delete(deleting, context: context) }
                deleting = nil
            }
        } message: {
            Text("Its pages are removed from this iPhone. This can't be undone.")
        }
    }

    @ViewBuilder
    private var content: some View {
        if documents.isEmpty {
            ContentUnavailableView(
                "No scans yet",
                systemImage: "doc.viewfinder",
                description: Text("Tap Scan to capture a document, or import photos.")
            )
        } else if filtered.isEmpty {
            ContentUnavailableView.search(text: search)
        } else {
            ScrollView {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 16)], spacing: 20) {
                    ForEach(filtered) { document in
                        NavigationLink(value: document) {
                            DocumentCard(document: document)
                        }
                        .buttonStyle(.plain)
                        .contextMenu {
                            Button {
                                renameText = document.title
                                renaming = document
                            } label: { Label("Rename", systemImage: "pencil") }
                            Button(role: .destructive) {
                                deleting = document
                            } label: { Label("Delete", systemImage: "trash") }
                        }
                    }
                }
                .padding()
            }
        }
    }

    private var scanButton: some View {
        Button {
            if DocumentScannerView.isSupported {
                showScanner = true
            } else {
                showScannerUnavailable = true
            }
        } label: {
            Label("Scan", systemImage: "camera.viewfinder")
                .font(.headline)
                .padding(.horizontal, 28)
                .padding(.vertical, 14)
        }
        .buttonStyle(.borderedProminent)
        .buttonBorderShape(.capsule)
        .shadow(radius: 6, y: 3)
        .padding(.bottom, 8)
    }

    private func createDocument(from images: [UIImage], detectEdges: Bool) async {
        guard !images.isEmpty else { return }
        working = true
        let document = ScanDocument(title: ScanDocument.defaultTitle())
        context.insert(document)
        await PageService.addPages(images, to: document, detectEdges: detectEdges)
        working = false
        path.append(document)
    }
}

struct DocumentCard: View {
    let document: ScanDocument

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack {
                RoundedRectangle(cornerRadius: 12)
                    .fill(Color(.secondarySystemBackground))
                if let first = document.orderedPages.first {
                    PageImageView(page: first, thumbnail: true)
                        .padding(8)
                } else {
                    Image(systemName: "doc")
                        .font(.largeTitle)
                        .foregroundStyle(.secondary)
                }
            }
            .aspectRatio(3 / 4, contentMode: .fit)
            .overlay(alignment: .bottomTrailing) {
                Text("\(document.pages.count)")
                    .font(.caption2.bold())
                    .padding(.horizontal, 7)
                    .padding(.vertical, 3)
                    .background(.ultraThinMaterial, in: Capsule())
                    .padding(8)
            }

            Text(document.title)
                .font(.subheadline.weight(.medium))
                .lineLimit(1)
            Text(document.updatedAt.formatted(date: .abbreviated, time: .shortened))
                .font(.caption)
                .foregroundStyle(.secondary)
        }
    }
}
