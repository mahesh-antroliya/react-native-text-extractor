import CoreGraphics
import Foundation

/// Corners in image pixels, clockwise from the text's own top left. Text may be tilted.
struct Quad {
  var topLeft, topRight, bottomRight, bottomLeft: CGPoint

  var points: [CGPoint] { [topLeft, topRight, bottomRight, bottomLeft] }

  /// How far a point is from the text; zero when it is on it.
  func distance(to p: CGPoint) -> CGFloat {
    let a = middle(topLeft, bottomLeft)
    let b = middle(topRight, bottomRight)
    let d = CGPoint(x: b.x - a.x, y: b.y - a.y)
    let t = min(1, max(0, ((p.x - a.x) * d.x + (p.y - a.y) * d.y) / max(1, d.x * d.x + d.y * d.y)))
    let height = hypot(topLeft.x - bottomLeft.x, topLeft.y - bottomLeft.y)
    return max(0, hypot(p.x - a.x - t * d.x, p.y - a.y - t * d.y) - height / 2)
  }

  private func middle(_ a: CGPoint, _ b: CGPoint) -> CGPoint {
    CGPoint(x: (a.x + b.x) / 2, y: (a.y + b.y) / 2)
  }
}

struct Line {
  let text: String
  let quad: Quad
  /// Corners of part of the line, if known.
  var part: (Range<String.Index>) -> Quad? = { _ in nil }
}

struct Link {
  let type: String
  let text: String
  let url: String
  let quad: Quad
}

/// The text of one image, in reading order.
final class TextLayout {
  let size: CGSize
  let lines: [Line]
  let text: String
  let links: [Link]

  init(lines unordered: [Line], size: CGSize) {
    self.size = size
    let ordered = readingOrder(unordered)
    lines = ordered.map(\.line)
    var text = ""
    for (index, item) in ordered.enumerated() {
      if index > 0 { text += item.continuesRow ? "\t" : "\n" }
      text += item.line.text
    }
    self.text = text
    links = lines.flatMap { line in
      findLinks(in: line.text).map { found in
        Link(type: found.type, text: found.text, url: found.url, quad: line.part(found.range) ?? line.quad)
      }
    }
  }

  func link(at p: CGPoint, reach: CGFloat) -> Link? {
    links
      .map { ($0, $0.quad.distance(to: p)) }
      .filter { $0.1 <= reach }
      .min { $0.1 < $1.1 }?.0
  }

  /// The one link a selection covers or lies within, or nil if there are none or several.
  func link(inSelection selection: String) -> Link? {
    let selected = selection.trimmingCharacters(in: .whitespacesAndNewlines)
    guard selected.count >= 3 else { return nil }
    let found = links.filter { selected.contains($0.text) || $0.text.contains(selected) }
    return Set(found.map(\.url)).count == 1 ? found.first : nil
  }
}

// MARK: Links

struct FoundLink {
  let type: String
  let text: String
  let url: String
  let range: Range<String.Index>
}

private let patterns: [(type: String, regex: NSRegularExpression)] = [
  ("email", #"[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}"#),
  // Not every character: Chinese and Japanese go on right after a link, without a space.
  ("url", #"(?:https?://|www\.)[!#-;=?-~\u00C0-\u024F]+"#),
  // Only numbers with a country code: receipts are full of other long numbers.
  ("phone", #"\+\d(?:[ ()-]{0,2}\d){7,14}"#),
].map { ($0.0, try! NSRegularExpression(pattern: $0.1, options: .caseInsensitive)) }

func findLinks(in text: String) -> [FoundLink] {
  var found: [FoundLink] = []
  for (type, regex) in patterns {
    for match in regex.matches(in: text, range: NSRange(text.startIndex..., in: text)) {
      guard var range = Range(match.range, in: text) else { continue }
      if type == "url" { range = trimURL(text, range) }
      if found.contains(where: { $0.range.overlaps(range) }) { continue }
      let value = String(text[range])
      let url: String
      switch type {
      case "email": url = "mailto:" + value
      case "phone": url = "tel:" + value.filter { "+0123456789".contains($0) }
      default: url = value.lowercased().hasPrefix("www.") ? "https://" + value : value
      }
      found.append(FoundLink(type: type, text: value, url: url, range: range))
    }
  }
  return found.sorted { $0.range.lowerBound < $1.range.lowerBound }
}

/// Leaves out punctuation that belongs to the sentence around the link.
private func trimURL(_ text: String, _ range: Range<String.Index>) -> Range<String.Index> {
  var end = range.upperBound
  while end > range.lowerBound {
    let before = text.index(before: end)
    let value = text[range.lowerBound..<end]
    let unopened = text[before] == ")" && value.filter { $0 == ")" }.count > value.filter { $0 == "(" }.count
    guard ".,;:!?'\u{2019}\u{201D}".contains(text[before]) || unopened else { break }
    end = before
  }
  return range.lowerBound..<end
}

// MARK: Reading order

struct OrderedLine {
  let line: Line
  let continuesRow: Bool
}

/// Vision returns loose lines, reading tables column by column. This sorts them into visual rows,
/// allowing for a tilted photo, but keeps paragraphs in one piece so that newspaper columns are not
/// mixed together.
func readingOrder(_ lines: [Line]) -> [OrderedLine] {
  guard !lines.isEmpty else { return [] }
  let angles = lines.map { line in
    atan2(line.quad.topRight.y - line.quad.topLeft.y, line.quad.topRight.x - line.quad.topLeft.x)
  }.sorted()
  let tilt = angles[angles.count / 2]

  struct Piece {
    var lines: [Line]
    var left, top, bottom: CGFloat
    /// Of the last line, to decide whether the next one continues the paragraph.
    var lastTop: CGFloat
    var height: CGFloat { bottom - top }
    var lastHeight: CGFloat { bottom - lastTop }

    func sharesRow(with other: Piece) -> Bool {
      min(bottom, other.bottom) - max(top, other.top) > 0.5 * min(height, other.height)
    }
  }

  let single = lines.map { line -> Piece in
    let xs = line.quad.points.map { $0.x * cos(tilt) + $0.y * sin(tilt) }
    let ys = line.quad.points.map { -$0.x * sin(tilt) + $0.y * cos(tilt) }
    return Piece(lines: [line], left: xs.min()!, top: ys.min()!, bottom: ys.max()!, lastTop: ys.min()!)
  }.sorted { $0.top < $1.top }

  // Lines of similar height that start at the same place, one right under the other.
  var blocks: [Piece] = []
  for piece in single {
    let height = piece.height
    let match = blocks.lastIndex { block in
      let gap = piece.top - block.bottom
      return abs(block.left - piece.left) < height && gap > -0.5 * height && gap < 0.9 * height
        && (0.7...1.4).contains(block.lastHeight / max(1, height))
    }
    if let match {
      blocks[match].lines += piece.lines
      blocks[match].left = min(blocks[match].left, piece.left)
      blocks[match].bottom = piece.bottom
      blocks[match].lastTop = piece.top
    } else {
      blocks.append(piece)
    }
  }
  var pieces = blocks.filter { isParagraph($0.lines) }
  let used = Set(pieces.flatMap { $0.lines.map { [$0.quad.topLeft.x, $0.quad.topLeft.y] } })
  pieces += single.filter { !used.contains([$0.lines[0].quad.topLeft.x, $0.lines[0].quad.topLeft.y]) }

  var rows: [[Piece]] = []
  for piece in pieces.sorted(by: { $0.top < $1.top }) {
    if let tallest = rows.last?.max(by: { $0.height < $1.height }), piece.sharesRow(with: tallest) {
      rows[rows.count - 1].append(piece)
    } else {
      rows.append([piece])
    }
  }

  return rows.flatMap { row -> [OrderedLine] in
    let row = row.sorted { $0.left < $1.left }
    return row.enumerated().flatMap { index, piece in
      piece.lines.enumerated().map { i, line in
        let cell = index > 0 && piece.lines.count == 1 && row[index - 1].lines.count == 1
        return OrderedLine(line: line, continuesRow: i == 0 && cell)
      }
    }
  }
}

/// Chinese and Japanese characters. They are written without spaces; about two make a word.
private func unspaced(_ text: String) -> Int {
  text.unicodeScalars.filter { (0x3041...0x30FF).contains($0.value) || (0x3400...0x9FFF).contains($0.value) }.count
}

private func isParagraph(_ lines: [Line]) -> Bool {
  let words = lines.reduce(0) { $0 + $1.text.split(separator: " ").count + unspaced($1.text) / 2 }
  return lines.count >= 3 && words >= lines.count * 3
}
