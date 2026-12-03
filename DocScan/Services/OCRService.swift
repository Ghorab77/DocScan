import UIKit
import Vision

/// On-device text recognition with Apple's Vision framework. No network.
enum OCRService {
    /// Languages Vision can read on this device and iOS version (shown in Settings).
    static func supportedLanguages() -> [String] {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        return (try? request.supportedRecognitionLanguages()) ?? []
    }

    static func recognize(_ image: UIImage) -> [OCRLine] {
        guard let cgImage = image.cgImage else { return [] }

        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = true
        request.automaticallyDetectsLanguage = true
        // Vision may stay on English unless other languages are asked for explicitly.
        // Ask for Arabic and English when this iOS version supports them.
        let supported = Set((try? request.supportedRecognitionLanguages()) ?? [])
        let preferred = ["ar-SA", "en-US"].filter { supported.contains($0) }
        if !preferred.isEmpty {
            request.recognitionLanguages = preferred
        }

        let handler = VNImageRequestHandler(cgImage: cgImage, options: [:])
        do {
            try handler.perform([request])
        } catch {
            return []
        }

        return (request.results ?? []).compactMap { observation in
            guard let candidate = observation.topCandidates(1).first else { return nil }
            let box = observation.boundingBox // bottom-left origin
            return OCRLine(
                text: candidate.string,
                x: box.minX,
                y: 1 - box.maxY,
                width: box.width,
                height: box.height
            )
        }
    }
}
