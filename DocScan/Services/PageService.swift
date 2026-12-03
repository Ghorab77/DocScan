import UIKit
import SwiftData

enum AppSettings {
    static let defaultFilterKey = "defaultFilter"
    static let autoCropImportsKey = "autoCropImports"
    static let appLockKey = "appLock"

    static var defaultFilter: ScanFilter {
        ScanFilter(rawValue: UserDefaults.standard.string(forKey: defaultFilterKey) ?? "") ?? .enhance
    }

    static var autoCropImports: Bool {
        UserDefaults.standard.object(forKey: autoCropImportsKey) as? Bool ?? true
    }
}

/// Adds, edits and removes pages. Heavy image work runs off the main thread;
/// model changes happen on the main actor.
@MainActor
enum PageService {
    /// Adds pages and returns once their images are ready. Text recognition continues in the background.
    static func addPages(_ images: [UIImage], to document: ScanDocument, detectEdges: Bool) async {
        var nextIndex = (document.pages.map(\.index).max() ?? -1) + 1
        let filter = AppSettings.defaultFilter
        var added: [ScanPage] = []

        for image in images {
            let id = UUID()
            let quad: Quad? = await Task.detached(priority: .userInitiated) { () -> Quad? in
                let source = ImageProcessor.normalized(image)
                try? ImageStore.write(source, to: ImageStore.sourceURL(id), quality: 0.92)
                let quad = detectEdges ? ImageProcessor.detectQuad(in: source) : nil
                renderFiles(id: id, source: source, quad: quad, quarterTurns: 0, filter: filter)
                return quad
            }.value

            let page = ScanPage(uuid: id, index: nextIndex, filter: filter)
            page.quad = quad
            document.pages.append(page)
            added.append(page)
            nextIndex += 1
        }

        document.updatedAt = .now
        try? document.modelContext?.save()

        Task {
            for page in added { await recognizeText(page) }
        }
    }

    static func setFilter(_ filter: ScanFilter, for page: ScanPage) async {
        guard page.filter != filter else { return }
        page.filter = filter
        await rerender(page, recognizeAgain: false)
    }

    static func rotate(_ page: ScanPage, by quarterTurns: Int) async {
        page.quarterTurns = ((page.quarterTurns + quarterTurns) % 4 + 4) % 4
        await rerender(page, recognizeAgain: true)
    }

    static func setCrop(_ quad: Quad?, for page: ScanPage) async {
        page.quad = (quad == .full) ? nil : quad
        await rerender(page, recognizeAgain: true)
    }

    static func rerender(_ page: ScanPage, recognizeAgain: Bool) async {
        let id = page.uuid
        let quad = page.quad
        let turns = page.quarterTurns
        let filter = page.filter

        await Task.detached(priority: .userInitiated) {
            guard let source = ImageStore.load(ImageStore.sourceURL(id)) else { return }
            renderFiles(id: id, source: source, quad: quad, quarterTurns: turns, filter: filter)
        }.value

        guard page.modelContext != nil else { return }
        page.renderVersion += 1
        page.document?.updatedAt = .now
        try? page.modelContext?.save()

        if recognizeAgain { await recognizeText(page) }
    }

    static func recognizeText(_ page: ScanPage) async {
        let id = page.uuid
        let lines = await Task.detached(priority: .utility) { () -> [OCRLine] in
            guard let image = ImageStore.load(ImageStore.renderedURL(id)) else { return [] }
            return OCRService.recognize(image)
        }.value

        guard page.modelContext != nil else { return } // deleted meanwhile
        page.ocrLines = lines
        try? page.modelContext?.save()
    }

    static func delete(_ page: ScanPage) {
        let id = page.uuid
        let document = page.document
        let context = page.modelContext

        if let document {
            document.pages.removeAll { $0.uuid == id }
            for (index, remaining) in document.orderedPages.enumerated() {
                remaining.index = index
            }
            document.updatedAt = .now
        }
        context?.delete(page)
        ImageStore.delete(id)
        try? context?.save()
    }

    static func delete(_ document: ScanDocument, context: ModelContext) {
        for page in document.pages { ImageStore.delete(page.uuid) }
        context.delete(document)
        try? context.save()
    }

    static func reorder(_ pages: [ScanPage]) {
        for (index, page) in pages.enumerated() { page.index = index }
        pages.first?.document?.updatedAt = .now
        try? pages.first?.modelContext?.save()
    }

    nonisolated static func renderFiles(id: UUID, source: UIImage, quad: Quad?, quarterTurns: Int, filter: ScanFilter) {
        let rendered = ImageProcessor.render(source: source, quad: quad, quarterTurns: quarterTurns, filter: filter)
        try? ImageStore.write(rendered, to: ImageStore.renderedURL(id))
        try? ImageStore.write(ImageProcessor.thumbnail(of: rendered), to: ImageStore.thumbnailURL(id), quality: 0.8)
    }
}
