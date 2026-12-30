import Foundation

/// The kinds of writing an app can ask for. Apple's readers also find out by themselves.
enum Script: String {
  case latin, chinese, japanese, korean, devanagari

  /// Nil to let Apple detect the language, which it does well for Latin script too.
  private var languages: [String]? {
    switch self {
    case .latin: return nil
    case .chinese: return ["zh-Hans", "zh-Hant"]
    case .japanese: return ["ja-JP"]
    case .korean: return ["ko-KR"]
    case .devanagari: return ["hi-IN", "mr-IN"]
    }
  }

  /// The languages to ask for, or nil to detect them. Which ones exist depends on the iOS version.
  func languages(from supported: [String]) throws -> [String]? {
    guard let languages else { return nil }
    let usable = languages.filter(supported.contains)
    if usable.isEmpty {
      throw ExtractorError(code: "E_MODEL", message: "This version of iOS cannot read \(rawValue) text")
    }
    return usable
  }
}
