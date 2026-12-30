import UIKit
import VisionKit

/// Shows an image and lets the user select, copy and tap the text inside it. Selection is Apple's
/// Live Text; links use our own reading of the image so that they work the same as on Android.
/// Declared for Objective-C in RNTECore.h.
@objc(RNTESelectableImageView)
public final class SelectableImageView: UIView, UIGestureRecognizerDelegate {
  @objc public var onText: ((String) -> Void)?
  @objc public var onSelection: ((String) -> Void)?
  @objc public var onCopy: ((String) -> Void)?
  @objc public var onLink: ((_ type: String, _ text: String, _ url: String) -> Void)?
  @objc public var onError: ((_ code: String, _ message: String) -> Void)?

  private let imageView = UIImageView()
  private var uri: String?
  /// Nil to detect it.
  private var script: Script?
  private var work: Task<Void, Never>?
  private var layout: TextLayout?
  private var selectable = true
  private var links = true
  private var touchedAt: TimeInterval = 0
  /// An ImageAnalysisInteraction, which needs iOS 16.
  private var liveText: AnyObject?
  /// The view whose text was selected last. Only one keeps its selection, as with normal text.
  private static weak var selected: SelectableImageView?

  @objc override public init(frame: CGRect) {
    super.init(frame: frame)
    clipsToBounds = true
    imageView.contentMode = .scaleAspectFit
    imageView.isUserInteractionEnabled = true
    imageView.frame = bounds
    imageView.autoresizingMask = [.flexibleWidth, .flexibleHeight]
    addSubview(imageView)

    let tap = UITapGestureRecognizer(target: self, action: #selector(tapped))
    tap.delegate = self
    addGestureRecognizer(tap)

    if #available(iOS 16.0, *), ImageAnalyzer.isSupported {
      let interaction = ImageAnalysisInteraction(self)
      interaction.preferredInteractionTypes = .textSelection
      interaction.isSupplementaryInterfaceHidden = true
      // Apple's link card would skip onLink. Without it a long press selects, and the menu has Open.
      interaction.allowLongPressForDataDetectorsInTextMode = false
      imageView.addInteraction(interaction)
      liveText = interaction
    }
    NotificationCenter.default.addObserver(
      self, selector: #selector(copied), name: UIPasteboard.changedNotification, object: nil)
  }

  required init?(coder: NSCoder) { fatalError("init(coder:) is not used") }

  deinit { work?.cancel() }

  // MARK: Props

  @objc public func setUri(_ value: String?) {
    guard value != uri else { return }
    uri = value
    work?.cancel()
    clearSelection()
    imageView.image = nil
    layout = nil
    if #available(iOS 16.0, *) { interaction?.analysis = nil }
    guard let value, !value.isEmpty else { return }
    work = Task { [weak self] in
      do {
        let image = try await ImageLoader.load(value)
        guard !Task.isCancelled else { return }
        self?.imageView.image = UIImage(cgImage: image)
        let layout = try await Recognizer.read(image, uri: value, script: self?.script)
        guard !Task.isCancelled else { return }
        self?.layout = layout
        self?.onText?(layout.text)
        await self?.prepareSelection(image, uri: value)
      } catch {
        guard !Task.isCancelled else { return }
        let known = error as? ExtractorError
        self?.onError?(known?.code ?? "E_TEXT", known?.message ?? error.localizedDescription)
      }
    }
  }

  /// Set before the uri, so that a new image is only read once.
  @objc public func setScript(_ value: String) {
    let next = Script(rawValue: value)
    guard next != script else { return }
    script = next
    guard let current = uri else { return }
    setUri(nil)
    setUri(current)
  }

  @objc public func setResizeMode(_ value: String) {
    switch value {
    case "cover": imageView.contentMode = .scaleAspectFill
    case "stretch": imageView.contentMode = .scaleToFill
    default: imageView.contentMode = .scaleAspectFit
    }
    if #available(iOS 16.0, *) { interaction?.setContentsRectNeedsUpdate() }
  }

  @objc public func setSelectable(_ value: Bool) {
    guard value != selectable else { return }
    selectable = value
    if #available(iOS 16.0, *) { interaction?.preferredInteractionTypes = value ? .textSelection : [] }
    if !value { clearSelection() }
    // Turned on after the image was read, so it was not prepared for selection then.
    if value, layout != nil, let uri, let image = imageView.image?.cgImage {
      work = Task { [weak self] in await self?.prepareSelection(image, uri: uri) }
    }
  }

  @objc public func setLinks(_ value: Bool) { links = value }

  @objc public func setSelectionColor(_ value: UIColor?) { imageView.tintColor = value }

  // MARK: Links

  private func link(at point: CGPoint) -> Link? {
    guard links, let layout, bounds.width > 0, bounds.height > 0 else { return nil }
    var sx = bounds.width / layout.size.width
    var sy = bounds.height / layout.size.height
    if imageView.contentMode != .scaleToFill {
      sx = imageView.contentMode == .scaleAspectFill ? max(sx, sy) : min(sx, sy)
      sy = sx
    }
    let p = CGPoint(
      x: (point.x - (bounds.width - layout.size.width * sx) / 2) / sx,
      y: (point.y - (bounds.height - layout.size.height * sy) / 2) / sy)
    return layout.link(at: p, reach: 10 / min(sx, sy))
  }

  @objc private func tapped(_ tap: UITapGestureRecognizer) {
    // Holding a link selects it, and must not open it as well.
    guard ProcessInfo.processInfo.systemUptime - touchedAt < 0.4 else { return }
    link(at: tap.location(in: self)).map(open)
  }

  private func open(_ link: Link) { onLink?(link.type, link.text, link.url) }

  public func gestureRecognizer(_ gesture: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
    // The first tap while text is selected only clears the selection.
    if #available(iOS 16.0, *), interaction?.hasActiveTextSelection == true { return false }
    touchedAt = touch.timestamp
    return link(at: touch.location(in: self)) != nil
  }

  public func gestureRecognizer(
    _ gesture: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer
  ) -> Bool {
    // Together with Live Text's own gestures, but instead of a Pressable around this view.
    other.view?.isDescendant(of: self) == true
  }

  /// Adds Open to the selection menu when a link is selected.
  override public func buildMenu(with builder: UIMenuBuilder) {
    super.buildMenu(with: builder)
    guard #available(iOS 17.0, *), links, builder.system != .main, let interaction,
          let link = layout?.link(inSelection: interaction.selectedText)
    else { return }
    let action = UIAction(title: "Open", image: UIImage(systemName: "safari")) { [weak self] _ in
      self?.open(link)
      self?.clearSelection()
    }
    builder.insertSibling(
      UIMenu(title: "", options: .displayInline, children: [action]), afterMenu: .standardEdit)
  }

  // MARK: Selection

  private func clearSelection() {
    if #available(iOS 16.0, *), interaction?.hasActiveTextSelection == true { interaction?.resetTextSelection() }
  }

  /// Live Text has no callback for copying, but it only happens while text here is selected.
  @objc private func copied() {
    guard #available(iOS 16.0, *), let interaction, interaction.hasActiveTextSelection else { return }
    if #available(iOS 17.0, *) {
      onCopy?(interaction.selectedText)
    } else {
      onCopy?(UIPasteboard.general.string ?? "")
    }
  }

  private func prepareSelection(_ image: CGImage, uri: String) async {
    guard #available(iOS 16.0, *), let interaction, selectable, layout?.lines.isEmpty == false else { return }
    let analysis = try? await LiveText.analyze(image, uri: uri, script: script)
    guard !Task.isCancelled, self.uri == uri else { return }
    interaction.analysis = analysis
    interaction.preferredInteractionTypes = selectable ? .textSelection : []
  }
}

@available(iOS 16.0, *)
extension SelectableImageView: ImageAnalysisInteractionDelegate {
  private var interaction: ImageAnalysisInteraction? { liveText as? ImageAnalysisInteraction }

  @available(iOS 17.0, *)
  public func textSelectionDidChange(_ interaction: ImageAnalysisInteraction) {
    if interaction.hasActiveTextSelection, Self.selected !== self {
      Self.selected?.clearSelection()
      Self.selected = self
    }
    onSelection?(interaction.selectedText)
  }
}

@available(iOS 16.0, *)
private enum LiveText {
  private static let analyzer = ImageAnalyzer()
  private static let cache: NSCache<NSString, ImageAnalysis> = {
    let cache = NSCache<NSString, ImageAnalysis>()
    cache.countLimit = 30
    return cache
  }()

  static func analyze(_ image: CGImage, uri: String, script: Script?) async throws -> ImageAnalysis {
    let key = "\(script?.rawValue ?? "auto") \(uri)@\(image.width)x\(image.height)" as NSString
    if let analysis = cache.object(forKey: key) { return analysis }
    var configuration = ImageAnalyzer.Configuration([.text])
    if let languages = try script?.languages(from: ImageAnalyzer.supportedTextRecognitionLanguages) {
      configuration.locales = languages
    }
    let analysis = try await analyzer.analyze(image, orientation: .up, configuration: configuration)
    cache.setObject(analysis, forKey: key)
    return analysis
  }
}
