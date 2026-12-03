import Foundation
import SwiftData

@Model
final class ScanDocument {
    @Attribute(.unique) var uuid: UUID
    var title: String
    var createdAt: Date
    var updatedAt: Date

    @Relationship(deleteRule: .cascade, inverse: \ScanPage.document)
    var pages: [ScanPage] = []

    init(title: String) {
        self.uuid = UUID()
        self.title = title
        self.createdAt = .now
        self.updatedAt = .now
    }

    var orderedPages: [ScanPage] {
        pages.sorted { $0.index < $1.index }
    }

    var allText: String {
        orderedPages
            .map(\.ocrText)
            .filter { !$0.isEmpty }
            .joined(separator: "\n\n")
    }

    static func defaultTitle() -> String {
        "Scan " + Date.now.formatted(date: .abbreviated, time: .shortened)
    }
}

@Model
final class ScanPage {
    @Attribute(.unique) var uuid: UUID
    var index: Int
    var filterRaw: String
    var quarterTurns: Int
    var quadData: Data?
    var ocrText: String
    var ocrData: Data?
    /// Bumped every time the rendered image file changes, so views reload it.
    var renderVersion: Int
    var document: ScanDocument?

    init(uuid: UUID, index: Int, filter: ScanFilter) {
        self.uuid = uuid
        self.index = index
        self.filterRaw = filter.rawValue
        self.quarterTurns = 0
        self.ocrText = ""
        self.renderVersion = 0
    }

    var filter: ScanFilter {
        get { ScanFilter(rawValue: filterRaw) ?? .original }
        set { filterRaw = newValue.rawValue }
    }

    var quad: Quad? {
        get { quadData.flatMap { try? JSONDecoder().decode(Quad.self, from: $0) } }
        set { quadData = newValue.flatMap { try? JSONEncoder().encode($0) } }
    }

    var ocrLines: [OCRLine] {
        get { ocrData.flatMap { try? JSONDecoder().decode([OCRLine].self, from: $0) } ?? [] }
        set {
            ocrData = try? JSONEncoder().encode(newValue)
            ocrText = newValue.map(\.text).joined(separator: "\n")
        }
    }
}
