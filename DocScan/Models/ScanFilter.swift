import CoreGraphics
import Foundation

/// Look applied to a page when it is rendered. The original capture is never modified.
enum ScanFilter: String, CaseIterable, Identifiable, Codable {
    case original
    case enhance
    case grayscale
    case blackWhite

    var id: String { rawValue }

    var title: String {
        switch self {
        case .original: "Original"
        case .enhance: "Magic"
        case .grayscale: "Grayscale"
        case .blackWhite: "B&W"
        }
    }

    var systemImage: String {
        switch self {
        case .original: "photo"
        case .enhance: "wand.and.stars"
        case .grayscale: "circle.lefthalf.filled"
        case .blackWhite: "doc.plaintext"
        }
    }
}

/// Four page corners, normalized to 0...1 with the origin at the top-left of the source image.
struct Quad: Codable, Equatable {
    var topLeft: CGPoint
    var topRight: CGPoint
    var bottomRight: CGPoint
    var bottomLeft: CGPoint

    static let full = Quad(
        topLeft: CGPoint(x: 0, y: 0),
        topRight: CGPoint(x: 1, y: 0),
        bottomRight: CGPoint(x: 1, y: 1),
        bottomLeft: CGPoint(x: 0, y: 1)
    )

    enum Corner: Int, CaseIterable, Identifiable {
        case topLeft, topRight, bottomRight, bottomLeft
        var id: Int { rawValue }
    }

    subscript(corner: Corner) -> CGPoint {
        get {
            switch corner {
            case .topLeft: topLeft
            case .topRight: topRight
            case .bottomRight: bottomRight
            case .bottomLeft: bottomLeft
            }
        }
        set {
            switch corner {
            case .topLeft: topLeft = newValue
            case .topRight: topRight = newValue
            case .bottomRight: bottomRight = newValue
            case .bottomLeft: bottomLeft = newValue
            }
        }
    }

    var points: [CGPoint] { [topLeft, topRight, bottomRight, bottomLeft] }
}

/// One line of recognized text. The box is normalized to 0...1 with the origin at the top-left.
struct OCRLine: Codable, Hashable {
    var text: String
    var x: Double
    var y: Double
    var width: Double
    var height: Double
}
