import UIKit

/// Page images on disk, one folder per page:
///   source.jpg    the capture, never modified
///   rendered.jpg  source + crop + rotation + filter
///   thumb.jpg     small copy of rendered.jpg for grids
enum ImageStore {
    static let root: URL = {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Pages", isDirectory: true)
        try? FileManager.default.createDirectory(at: base, withIntermediateDirectories: true)
        return base
    }()

    static func folder(_ id: UUID) -> URL {
        let url = root.appendingPathComponent(id.uuidString, isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    static func sourceURL(_ id: UUID) -> URL { folder(id).appendingPathComponent("source.jpg") }
    static func renderedURL(_ id: UUID) -> URL { folder(id).appendingPathComponent("rendered.jpg") }
    static func thumbnailURL(_ id: UUID) -> URL { folder(id).appendingPathComponent("thumb.jpg") }

    static func write(_ image: UIImage, to url: URL, quality: CGFloat = 0.88) throws {
        guard let data = image.jpegData(compressionQuality: quality) else {
            throw CocoaError(.fileWriteUnknown)
        }
        try data.write(to: url, options: .atomic)
    }

    static func load(_ url: URL) -> UIImage? {
        UIImage(contentsOfFile: url.path)
    }

    static func delete(_ id: UUID) {
        try? FileManager.default.removeItem(at: root.appendingPathComponent(id.uuidString, isDirectory: true))
    }
}
