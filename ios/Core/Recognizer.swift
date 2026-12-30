import Vision

/// Reads text with Apple's Vision framework, on the device.
enum Recognizer {
  /// One image at a time: each read already uses several cores.
  private static let queue = DispatchQueue(label: "text-extractor", qos: .userInitiated)

  /// So that scrolling a list back and forth does not read the same image again.
  private static let cache: NSCache<NSString, TextLayout> = {
    let cache = NSCache<NSString, TextLayout>()
    cache.countLimit = 30
    return cache
  }()

  static func read(_ image: CGImage, uri: String, script: Script?) async throws -> TextLayout {
    let key = "\(script?.rawValue ?? "auto") \(uri)@\(image.width)x\(image.height)" as NSString
    if let layout = cache.object(forKey: key) { return layout }
    let layout: TextLayout = try await withCheckedThrowingContinuation { continuation in
      queue.async { continuation.resume(with: Result { try recognize(image, script) }) }
    }
    cache.setObject(layout, forKey: key)
    return layout
  }

  private static func recognize(_ image: CGImage, _ script: Script?) throws -> TextLayout {
    let request = VNRecognizeTextRequest()
    request.recognitionLevel = .accurate
    // Correction drops short items such as "x2" on receipts, and changes codes and names.
    request.usesLanguageCorrection = false
    if let languages = try script?.languages(from: request.supportedRecognitionLanguages()) {
      request.recognitionLanguages = languages
    } else if #available(iOS 16.0, *) {
      request.automaticallyDetectsLanguage = true
    }
    do {
      try VNImageRequestHandler(cgImage: image).perform([request])
    } catch {
      throw ExtractorError(code: "E_TEXT", message: error.localizedDescription)
    }

    let size = CGSize(width: image.width, height: image.height)
    // Vision counts from the bottom left, from 0 to 1.
    func quad(_ box: VNRectangleObservation) -> Quad {
      func point(_ p: CGPoint) -> CGPoint { CGPoint(x: p.x * size.width, y: (1 - p.y) * size.height) }
      return Quad(
        topLeft: point(box.topLeft), topRight: point(box.topRight),
        bottomRight: point(box.bottomRight), bottomLeft: point(box.bottomLeft))
    }
    let lines = (request.results ?? []).compactMap { observation -> Line? in
      guard let best = observation.topCandidates(1).first else { return nil }
      return Line(text: best.string, quad: quad(observation)) { range in
        (try? best.boundingBox(for: range)).flatMap { $0 }.map(quad)
      }
    }
    return TextLayout(lines: lines, size: size)
  }
}
