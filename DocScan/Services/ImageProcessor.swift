import UIKit
import Vision
import CoreImage
import CoreImage.CIFilterBuiltins

enum ImageProcessor {
    static let context = CIContext()

    /// Redraws the image upright (orientation .up, scale 1) and caps its longest side.
    static func normalized(_ image: UIImage, maxDimension: CGFloat = 3000) -> UIImage {
        let pixelWidth = image.size.width * image.scale
        let pixelHeight = image.size.height * image.scale
        let factor = min(1, maxDimension / max(pixelWidth, pixelHeight, 1))
        let target = CGSize(width: (pixelWidth * factor).rounded(), height: (pixelHeight * factor).rounded())

        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        return UIGraphicsImageRenderer(size: target, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: target))
        }
    }

    /// Finds the most likely document outline in a photo.
    static func detectQuad(in image: UIImage) -> Quad? {
        guard let cgImage = image.cgImage else { return nil }
        let request = VNDetectRectanglesRequest()
        request.maximumObservations = 1
        request.minimumConfidence = 0.6
        request.minimumAspectRatio = 0.2
        request.maximumAspectRatio = 1.0
        request.minimumSize = 0.2
        request.quadratureTolerance = 30

        let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
        try? handler.perform([request])
        guard let box = request.results?.first else { return nil }

        // Vision uses a bottom-left origin; Quad uses top-left.
        func flip(_ p: CGPoint) -> CGPoint { CGPoint(x: p.x, y: 1 - p.y) }
        return Quad(
            topLeft: flip(box.topLeft),
            topRight: flip(box.topRight),
            bottomRight: flip(box.bottomRight),
            bottomLeft: flip(box.bottomLeft)
        )
    }

    /// source -> perspective crop -> rotation -> filter.
    static func render(source: UIImage, quad: Quad?, quarterTurns: Int, filter: ScanFilter) -> UIImage {
        guard let cgImage = source.cgImage else { return source }
        var image = CIImage(cgImage: cgImage)
        let extent = image.extent

        if let quad, quad != .full {
            // Core Image uses a bottom-left origin in pixels.
            func point(_ p: CGPoint) -> CGPoint {
                CGPoint(x: p.x * extent.width, y: (1 - p.y) * extent.height)
            }
            let correction = CIFilter.perspectiveCorrection()
            correction.inputImage = image
            correction.topLeft = point(quad.topLeft)
            correction.topRight = point(quad.topRight)
            correction.bottomRight = point(quad.bottomRight)
            correction.bottomLeft = point(quad.bottomLeft)
            if let output = correction.outputImage { image = output }
        }

        image = image.oriented(orientation(forQuarterTurns: quarterTurns))
        image = image.transformed(by: CGAffineTransform(translationX: -image.extent.minX, y: -image.extent.minY))
        let bounds = image.extent.integral

        image = apply(filter, to: image).cropped(to: bounds)

        guard let output = context.createCGImage(image, from: bounds) else { return source }
        return UIImage(cgImage: output)
    }

    static func thumbnail(of image: UIImage, maxDimension: CGFloat = 480) -> UIImage {
        let factor = min(1, maxDimension / max(image.size.width, image.size.height, 1))
        let size = CGSize(width: image.size.width * factor, height: image.size.height * factor)
        return image.preparingThumbnail(of: size) ?? image
    }

    private static func orientation(forQuarterTurns turns: Int) -> CGImagePropertyOrientation {
        switch ((turns % 4) + 4) % 4 {
        case 1: return .right
        case 2: return .down
        case 3: return .left
        default: return .up
        }
    }

    private static func apply(_ filter: ScanFilter, to image: CIImage) -> CIImage {
        switch filter {
        case .original:
            return image

        case .enhance:
            return documentEnhanced(image)

        case .grayscale:
            let controls = CIFilter.colorControls()
            controls.inputImage = image
            controls.saturation = 0
            controls.contrast = 1.1
            return controls.outputImage ?? image

        case .blackWhite:
            let controls = CIFilter.colorControls()
            controls.inputImage = documentEnhanced(image)
            controls.saturation = 0
            controls.contrast = 1.6
            controls.brightness = 0.05
            let sharpen = CIFilter.unsharpMask()
            sharpen.inputImage = controls.outputImage
            sharpen.radius = 2.5
            sharpen.intensity = 0.6
            return sharpen.outputImage ?? image
        }
    }

    /// Apple's document filter (iOS 16+): removes shadows, whitens paper, boosts contrast.
    /// Falls back to a plain contrast boost if it is unavailable.
    private static func documentEnhanced(_ image: CIImage) -> CIImage {
        if let enhancer = CIFilter(name: "CIDocumentEnhancer") {
            enhancer.setValue(image, forKey: kCIInputImageKey)
            enhancer.setValue(1.0, forKey: "inputAmount")
            if let output = enhancer.outputImage { return output }
        }
        let controls = CIFilter.colorControls()
        controls.inputImage = image
        controls.contrast = 1.25
        controls.saturation = 1.1
        controls.brightness = 0.04
        return controls.outputImage ?? image
    }
}
