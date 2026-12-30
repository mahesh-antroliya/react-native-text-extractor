import ImageIO
import UIKit

struct ExtractorError: Error {
  let code: String
  let message: String
}

/// Loads any uri that React Native gives an image: web, file, data, or a name in the app.
enum ImageLoader {
  /// Large enough to read small print, small enough to keep memory use reasonable.
  private static let maxSide = 2048

  private static let cache: NSCache<NSString, CGImage> = {
    let cache = NSCache<NSString, CGImage>()
    cache.totalCostLimit = 64 * 1024 * 1024
    return cache
  }()

  static func load(_ uri: String) async throws -> CGImage {
    if let image = cache.object(forKey: uri as NSString) { return image }
    let image = try await decode(uri)
    cache.setObject(image, forKey: uri as NSString, cost: image.bytesPerRow * image.height)
    return image
  }

  private static func decode(_ uri: String) async throws -> CGImage {
    guard let url = URL(string: uri) ?? uri.addingPercentEncoding(withAllowedCharacters: .urlFragmentAllowed).flatMap(URL.init(string:)),
          url.scheme != nil || uri.hasPrefix("/")
    else {
      return try named(uri)
    }
    if url.scheme == nil {
      if FileManager.default.fileExists(atPath: uri) { return try thumbnail(read(URL(fileURLWithPath: uri), uri), uri) }
      return try named(uri)
    }
    if url.isFileURL, !FileManager.default.fileExists(atPath: url.path) {
      // Newer React Native versions keep require()d images in an asset catalog, not as files.
      if let image = TextExtractor.packedImage?(url) { return try upright(image, uri) }
    }
    guard url.scheme == "http" || url.scheme == "https" else { return try thumbnail(read(url, uri), uri) }

    let data: Data
    let response: URLResponse
    do {
      (data, response) = try await URLSession.shared.data(from: url)
    } catch is CancellationError {
      throw CancellationError()
    } catch {
      throw failed(uri, error.localizedDescription)
    }
    if let status = (response as? HTTPURLResponse)?.statusCode, !(200..<300).contains(status) {
      throw failed(uri, "the server answered \(status)")
    }
    return try thumbnail(data, uri)
  }

  /// Images in the app's asset catalog.
  private static func named(_ name: String) throws -> CGImage {
    guard let image = UIImage(named: name) else {
      throw ExtractorError(code: "E_IMAGE", message: "No image found for \"\(name.prefix(200))\"")
    }
    return try upright(image, name)
  }

  private static func upright(_ image: UIImage, _ uri: String) throws -> CGImage {
    guard let pixels = image.cgImage else { throw failed(uri, "unknown image format") }
    let scale = min(1, CGFloat(maxSide) / CGFloat(max(pixels.width, pixels.height)))
    if image.imageOrientation == .up, scale == 1 { return pixels }
    let size = CGSize(
      width: (image.size.width * image.scale * scale).rounded(),
      height: (image.size.height * image.scale * scale).rounded())
    let format = UIGraphicsImageRendererFormat()
    format.scale = 1
    let drawn = UIGraphicsImageRenderer(size: size, format: format).image { _ in
      image.draw(in: CGRect(origin: .zero, size: size))
    }
    guard let result = drawn.cgImage else { throw failed(uri, "unknown image format") }
    return result
  }

  private static func read(_ url: URL, _ uri: String) throws -> Data {
    do {
      return try Data(contentsOf: url)
    } catch {
      throw failed(uri, error.localizedDescription)
    }
  }

  /// Decodes upright, applying the camera's rotation, and never larger than `maxSide`.
  private static func thumbnail(_ data: Data, _ uri: String) throws -> CGImage {
    let options: [CFString: Any] = [
      kCGImageSourceCreateThumbnailFromImageAlways: true,
      kCGImageSourceCreateThumbnailWithTransform: true,
      kCGImageSourceShouldCacheImmediately: true,
      kCGImageSourceThumbnailMaxPixelSize: maxSide,
    ]
    guard let source = CGImageSourceCreateWithData(data as CFData, nil),
          let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
    else {
      throw failed(uri, "unknown image format")
    }
    return image
  }

  private static func failed(_ uri: String, _ reason: String) -> ExtractorError {
    ExtractorError(code: "E_IMAGE", message: "Could not load \(uri.prefix(200)): \(reason)")
  }
}
