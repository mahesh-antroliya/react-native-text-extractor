import UIKit

/// The function behind `extractText()`. Declared for Objective-C in RNTECore.h.
@objc(RNTETextExtractor)
public final class TextExtractor: NSObject {
  /// Finds images that React Native packed into the app. Set by the bridge.
  @objc public static var packedImage: ((URL) -> UIImage?)?

  @objc public static func extract(
    _ uri: String,
    script: String,
    completion: @escaping (_ result: [String: Any]?, _ code: String?, _ message: String?) -> Void
  ) {
    Task.detached(priority: .userInitiated) {
      do {
        let layout = try await Recognizer.read(ImageLoader.load(uri), uri: uri, script: Script(rawValue: script))
        completion(describe(layout), nil, nil)
      } catch let error as ExtractorError {
        completion(nil, error.code, error.message)
      } catch {
        completion(nil, "E_TEXT", error.localizedDescription)
      }
    }
  }

  private static func describe(_ layout: TextLayout) -> [String: Any] {
    [
      "text": layout.text,
      "width": layout.size.width,
      "height": layout.size.height,
      "lines": layout.lines.map { line -> [String: Any] in
        ["text": line.text, "corners": line.quad.points.map { ["x": $0.x, "y": $0.y] }]
      },
    ]
  }
}
