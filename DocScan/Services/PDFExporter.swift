import UIKit
import CoreText

/// Builds exports in the temporary folder for the share sheet.
enum PDFExporter {
    struct PageInput {
        let id: UUID
        let lines: [OCRLine]
    }

    /// Searchable PDF: each page image with an invisible text layer on top
    /// (PDF text render mode 3), so readers can search, select and copy.
    static func makePDF(title: String, pages: [PageInput]) throws -> URL {
        let url = exportFolder().appendingPathComponent(fileName(title) + ".pdf")
        let format = UIGraphicsPDFRendererFormat()
        format.documentInfo = [
            kCGPDFContextTitle as String: title,
            kCGPDFContextCreator as String: "DocScan",
        ]
        let a4 = CGRect(x: 0, y: 0, width: 595, height: 842)
        let renderer = UIGraphicsPDFRenderer(bounds: a4, format: format)

        try renderer.writePDF(to: url) { context in
            for page in pages {
                autoreleasepool {
                    guard let image = jpegImage(at: ImageStore.renderedURL(page.id)) else { return }
                    let width: CGFloat = 595
                    let height = width * CGFloat(image.height) / CGFloat(max(image.width, 1))
                    let bounds = CGRect(x: 0, y: 0, width: width, height: height)
                    context.beginPage(withBounds: bounds, pageInfo: [:])

                    let cg = context.cgContext
                    // UIKit flips the PDF context; flip back to draw the CGImage upright.
                    cg.saveGState()
                    cg.translateBy(x: 0, y: height)
                    cg.scaleBy(x: 1, y: -1)
                    cg.draw(image, in: bounds)
                    cg.restoreGState()

                    drawInvisibleText(page.lines, pageBounds: bounds, in: cg)
                }
            }
        }
        return url
    }

    static func imageFiles(title: String, pageIDs: [UUID]) throws -> [URL] {
        let folder = exportFolder()
        let base = fileName(title)
        return try pageIDs.enumerated().map { offset, id in
            let target = folder.appendingPathComponent("\(base)-\(offset + 1).jpg")
            try? FileManager.default.removeItem(at: target)
            try FileManager.default.copyItem(at: ImageStore.renderedURL(id), to: target)
            return target
        }
    }

    static func textFile(title: String, text: String) throws -> URL {
        let url = exportFolder().appendingPathComponent(fileName(title) + ".txt")
        try text.write(to: url, atomically: true, encoding: .utf8)
        return url
    }

    // MARK: - Helpers

    /// A CGImage backed by the JPEG file, so Quartz embeds the JPEG bytes as-is
    /// instead of re-encoding them (keeps the PDF small).
    private static func jpegImage(at url: URL) -> CGImage? {
        guard let provider = CGDataProvider(url: url as CFURL) else { return nil }
        return CGImage(
            jpegDataProviderSource: provider,
            decode: nil,
            shouldInterpolate: true,
            intent: .defaultIntent
        )
    }

    private static func drawInvisibleText(_ lines: [OCRLine], pageBounds: CGRect, in cg: CGContext) {
        for line in lines where !line.text.isEmpty {
            // OCR boxes are top-left normalized, and so is the UIKit PDF context.
            let rect = CGRect(
                x: line.x * pageBounds.width,
                y: line.y * pageBounds.height,
                width: line.width * pageBounds.width,
                height: line.height * pageBounds.height
            )
            guard rect.width > 1, rect.height > 1 else { continue }

            let font = UIFont.systemFont(ofSize: rect.height * 0.85)
            let attributed = NSAttributedString(string: line.text, attributes: [.font: font])
            let ctLine = CTLineCreateWithAttributedString(attributed)
            let lineWidth = CTLineGetTypographicBounds(ctLine, nil, nil, nil)
            guard lineWidth > 0 else { continue }

            cg.saveGState()
            cg.setTextDrawingMode(.invisible)
            cg.textMatrix = .identity
            // Baseline near the bottom of the box; flip y for Core Text; stretch to box width.
            cg.translateBy(x: rect.minX, y: rect.maxY - rect.height * 0.2)
            cg.scaleBy(x: rect.width / CGFloat(lineWidth), y: -1)
            cg.textPosition = .zero
            CTLineDraw(ctLine, cg)
            cg.restoreGState()
        }
    }

    private static func exportFolder() -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Exports", isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    private static func fileName(_ title: String) -> String {
        let invalid = CharacterSet(charactersIn: "/\\:?%*|\"<>")
        let cleaned = title.components(separatedBy: invalid).joined(separator: "-")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return cleaned.isEmpty ? "Scan" : cleaned
    }
}
