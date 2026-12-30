// Runs on a Mac without Xcode projects: npm run test:ios
import CoreGraphics
import Foundation

func line(_ text: String, _ x: CGFloat, _ y: CGFloat, tilt: CGFloat = 0) -> Line {
  func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint {
    CGPoint(x: x * cos(tilt) - y * sin(tilt), y: x * sin(tilt) + y * cos(tilt))
  }
  func box(_ from: Int, _ to: Int) -> Quad {
    let a = x + CGFloat(from) * 10, b = x + CGFloat(to) * 10
    return Quad(topLeft: p(a, y), topRight: p(b, y), bottomRight: p(b, y + 20), bottomLeft: p(a, y + 20))
  }
  return Line(text: text, quad: box(0, text.count)) { range in
    box(text.distance(from: text.startIndex, to: range.lowerBound), text.distance(from: text.startIndex, to: range.upperBound))
  }
}

func layout(_ lines: [Line]) -> TextLayout { TextLayout(lines: lines, size: CGSize(width: 1000, height: 1000)) }

func receipt(_ tilt: CGFloat = 0) -> String {
  layout([
    line("Masala dosa", 0, 0, tilt: tilt), line("Filter coffee", 0, 40, tilt: tilt), line("Total 570", 0, 90, tilt: tilt),
    line("x2", 200, 2, tilt: tilt), line("x3", 200, 41, tilt: tilt),
    line("360", 300, 1, tilt: tilt), line("210", 300, 39, tilt: tilt),
  ]).text
}

var failures = 0
func expect<T: Equatable>(_ actual: T, _ wanted: T, _ name: String) {
  if actual == wanted { print("ok - \(name)") } else { failures += 1; print("not ok - \(name)\n  got    \(actual)\n  wanted \(wanted)") }
}

@main struct Tests {
  static func main() {
    let rows = "Masala dosa\tx2\t360\nFilter coffee\tx3\t210\nTotal 570"
    expect(receipt(), rows, "reads tables row by row")
    for tilt in [0.2, -0.4, 1.5, CGFloat.pi] { expect(receipt(tilt), rows, "reads a table tilted by \(tilt)") }

    let left = ["one two three", "four five six", "seven eight nine"]
    let right = ["ten eleven twelve", "alpha beta gamma", "delta epsilon zeta"]
    let page = [line("HEADLINE", 0, 0)]
      + right.enumerated().map { line($1, 300, 40 + CGFloat($0) * 25) }
      + left.enumerated().map { line($1, 0, 40 + CGFloat($0) * 25) }
    expect(layout(page).text, (["HEADLINE"] + left + right).joined(separator: "\n"), "keeps newspaper columns apart")

    let linked = layout([
      line("Mail biscuit@example.org.", 0, 0), line("See (www.example.com/a_(b)), or", 0, 60),
      line("call +91 22 5550 0199 now", 0, 120), line("Order 123456789012", 0, 180),
    ])
    let urls = ["mailto:biscuit@example.org", "https://www.example.com/a_(b)", "tel:+912255500199"]
    expect(linked.links.map(\.url), urls, "finds links")
    expect(linked.link(at: CGPoint(x: 100, y: 10), reach: 5)?.type, "email", "finds the link under a finger")
    expect(linked.link(at: CGPoint(x: 10, y: 10), reach: 5)?.type, nil, "does not link the words around it")

    expect(linked.link(inSelection: "example")?.type, nil, "is unsure when a selection fits several links")
    expect(linked.link(inSelection: "biscuit")?.type, "email", "opens a link from part of it")
    expect(linked.link(inSelection: "Mail biscuit@example.org.")?.type, "email", "opens a link inside a longer selection")
    expect(linked.link(inSelection: linked.text)?.type, nil, "does not guess between several links")
    expect(linked.link(inSelection: "Order")?.type, nil, "offers nothing for ordinary words")
    expect(findLinks(in: "详情见www.example.com/a，谢谢").map(\.url), ["https://www.example.com/a"], "ends a link where Chinese goes on")
    let chinese = ["今天天气非常好我们去", "公园散步然后回家吃饭", "晚上一起看了一部电影"]
    let more = ["明天要去学校学习中文", "老师说考试会比较简单", "大家都觉得非常的开心"]
    expect(
      layout(more.enumerated().map { line($1, 300, CGFloat($0) * 25) } + chinese.enumerated().map { line($1, 0, CGFloat($0) * 25) }).text,
      (chinese + more).joined(separator: "\n"), "keeps Chinese columns apart")
    expect(layout([]).text, "", "handles images without text")
    exit(failures == 0 ? 0 : 1)
  }
}
