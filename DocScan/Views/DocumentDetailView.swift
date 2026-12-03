import SwiftUI
import SwiftData
import PhotosUI

struct PageSelection: Identifiable {
    let index: Int
    var id: Int { index }
}

struct DocumentDetailView: View {
    @Bindable var document: ScanDocument
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss

    @State private var showScanner = false
    @State private var photoItems: [PhotosPickerItem] = []
    @State private var working = false
    @State private var viewer: PageSelection?
    @State private var showReorder = false
    @State private var showText = false
    @State private var showExport = false
    @State private var showRename = false
    @State private var renameText = ""
    @State private var confirmDelete = false

    private var pages: [ScanPage] { document.orderedPages }
    private var allTextReady: Bool { !pages.isEmpty && pages.allSatisfy { $0.ocrData != nil } }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 6) {
                    Text("\(pages.count) \(pages.count == 1 ? "page" : "pages")")
                    Text("·")
                    Text(document.updatedAt.formatted(date: .abbreviated, time: .shortened))
                    if allTextReady {
                        Text("·")
                        Label("Text recognized", systemImage: "checkmark")
                            .foregroundStyle(.green)
                    }
                }
                .font(.footnote)
                .foregroundStyle(.secondary)

                LazyVGrid(columns: [GridItem(.adaptive(minimum: 100), spacing: 12)], spacing: 18) {
                    ForEach(Array(pages.enumerated()), id: \.element.uuid) { index, page in
                        Button {
                            viewer = PageSelection(index: index)
                        } label: {
                            VStack(spacing: 6) {
                                PageImageView(page: page, thumbnail: true)
                                    .frame(height: 146)
                                    .shadow(color: .black.opacity(0.12), radius: 6, y: 3)
                                Text("\(index + 1)")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.secondary)
                            }
                        }
                        .buttonStyle(.plain)
                        .contextMenu {
                            Button(role: .destructive) {
                                PageService.delete(page)
                            } label: { Label("Delete page", systemImage: "trash") }
                        }
                    }
                }
                .padding(.top, 8)
            }
            .padding(.horizontal)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(document.title)
        .navigationBarTitleDisplayMode(.large)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button {
                        renameText = document.title
                        showRename = true
                    } label: { Label("Rename", systemImage: "pencil") }
                    PhotosPicker(selection: $photoItems, matching: .images) {
                        Label("Import photos", systemImage: "photo.on.rectangle")
                    }
                    Button {
                        Task { for page in pages { await PageService.recognizeText(page) } }
                    } label: { Label("Read text again", systemImage: "text.viewfinder") }
                    Button(role: .destructive) {
                        confirmDelete = true
                    } label: { Label("Delete document", systemImage: "trash") }
                } label: {
                    Image(systemName: "ellipsis.circle")
                }
            }
            ToolbarItemGroup(placement: .bottomBar) {
                Button { showScanner = true } label: { Label("Add pages", systemImage: "plus.viewfinder") }
                Spacer()
                Button { showReorder = true } label: { Label("Reorder", systemImage: "arrow.up.arrow.down") }
                    .disabled(pages.count < 2)
                Spacer()
                Button { showText = true } label: { Label("Text", systemImage: "text.alignleft") }
                Spacer()
                Button { showExport = true } label: { Label("Export", systemImage: "square.and.arrow.up") }
                    .disabled(pages.isEmpty)
            }
        }
        .overlay { if working { WorkingOverlay(text: "Processing pages…") } }
        .fullScreenCover(item: $viewer) { selection in
            PageViewerView(document: document, startIndex: selection.index)
        }
        .fullScreenCover(isPresented: $showScanner) {
            DocumentScannerView { images in
                showScanner = false
                Task { await add(images, detectEdges: false) }
            } onCancel: {
                showScanner = false
            }
            .ignoresSafeArea()
        }
        .sheet(isPresented: $showReorder) { ReorderPagesView(document: document) }
        .sheet(isPresented: $showText) { DocumentTextView(document: document) }
        .sheet(isPresented: $showExport) { ExportView(document: document) }
        .onChange(of: photoItems) { _, items in
            guard !items.isEmpty else { return }
            Task {
                working = true
                let images = await PhotoImport.images(from: items)
                photoItems = []
                working = false
                await add(images, detectEdges: AppSettings.autoCropImports)
            }
        }
        .alert("Rename", isPresented: $showRename) {
            TextField("Title", text: $renameText)
            Button("Save") {
                let title = renameText.trimmingCharacters(in: .whitespacesAndNewlines)
                if !title.isEmpty {
                    document.title = title
                    document.updatedAt = .now
                }
            }
            Button("Cancel", role: .cancel) {}
        }
        .confirmationDialog("Delete this document?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) {
                PageService.delete(document, context: context)
                dismiss()
            }
        } message: {
            Text("Its pages are removed from this iPhone. This can't be undone.")
        }
    }

    private func add(_ images: [UIImage], detectEdges: Bool) async {
        guard !images.isEmpty else { return }
        working = true
        await PageService.addPages(images, to: document, detectEdges: detectEdges)
        working = false
    }
}

/// All recognized text of a document, for reading and copying.
struct DocumentTextView: View {
    let document: ScanDocument
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                Text(document.allText.isEmpty ? "No text recognized yet." : document.allText)
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding()
            }
            .navigationTitle("Text")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
                ToolbarItem(placement: .primaryAction) {
                    Button("Copy") { UIPasteboard.general.string = document.allText }
                        .disabled(document.allText.isEmpty)
                }
            }
        }
    }
}

struct ReorderPagesView: View {
    let document: ScanDocument
    @Environment(\.dismiss) private var dismiss
    @State private var pages: [ScanPage] = []

    var body: some View {
        NavigationStack {
            List {
                ForEach(Array(pages.enumerated()), id: \.element.uuid) { index, page in
                    HStack(spacing: 12) {
                        PageImageView(page: page, thumbnail: true)
                            .frame(width: 44, height: 58)
                        Text("Page \(index + 1)")
                    }
                }
                .onMove { pages.move(fromOffsets: $0, toOffset: $1) }
            }
            .environment(\.editMode, .constant(.active))
            .navigationTitle("Reorder pages")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        PageService.reorder(pages)
                        dismiss()
                    }
                }
            }
            .onAppear { pages = document.orderedPages }
        }
    }
}
