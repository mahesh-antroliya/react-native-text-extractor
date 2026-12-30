#import "RNTEComponentView.h"

#import <React/RCTConversions.h>
#import <React/RCTFabricComponentsPlugins.h>
#import <react/renderer/components/TextExtractorSpec/ComponentDescriptors.h>
#import <react/renderer/components/TextExtractorSpec/EventEmitters.h>
#import <react/renderer/components/TextExtractorSpec/Props.h>

#import "RNTECore.h"

using namespace facebook::react;

static std::string str(NSString *value)
{
  return std::string(value.UTF8String ?: "");
}

@implementation RNTEComponentView {
  RNTESelectableImageView *_view;
}

+ (ComponentDescriptorProvider)componentDescriptorProvider
{
  return concreteComponentDescriptorProvider<TextExtractorViewComponentDescriptor>();
}

- (instancetype)initWithFrame:(CGRect)frame
{
  if (self = [super initWithFrame:frame]) {
    _props = std::make_shared<const TextExtractorViewProps>();
    RNTEConnectPackedImages();
    _view = [[RNTESelectableImageView alloc] initWithFrame:self.bounds];
    __weak RNTEComponentView *weakSelf = self;
    _view.onText = ^(NSString *text) {
      if (auto emitter = [weakSelf emitter]) emitter->onTextExtracted({.text = str(text)});
    };
    _view.onSelection = ^(NSString *text) {
      if (auto emitter = [weakSelf emitter]) emitter->onSelectionChange({.text = str(text)});
    };
    _view.onCopy = ^(NSString *text) {
      if (auto emitter = [weakSelf emitter]) emitter->onTextCopied({.text = str(text)});
    };
    _view.onLink = ^(NSString *type, NSString *text, NSString *url) {
      if (auto emitter = [weakSelf emitter])
        emitter->onLinkPress({.type = str(type), .text = str(text), .url = str(url)});
    };
    _view.onError = ^(NSString *code, NSString *message) {
      if (auto emitter = [weakSelf emitter])
        emitter->onExtractError({.code = str(code), .message = str(message)});
    };
    self.contentView = _view;
  }
  return self;
}

- (std::shared_ptr<const TextExtractorViewEventEmitter>)emitter
{
  return std::static_pointer_cast<const TextExtractorViewEventEmitter>(_eventEmitter);
}

- (void)updateProps:(Props::Shared const &)props oldProps:(Props::Shared const &)oldProps
{
  const auto &next = *std::static_pointer_cast<const TextExtractorViewProps>(props);
  [_view setResizeMode:[NSString stringWithUTF8String:toString(next.resizeMode).c_str()]];
  [_view setSelectable:next.selectable];
  [_view setLinks:next.links];
  [_view setSelectionColor:RCTUIColorFromSharedColor(next.selectionColor)];
  [_view setScript:[NSString stringWithUTF8String:toString(next.script).c_str()]];
  // Last, and always: a recycled view forgets its image. Setting the same one again does nothing.
  [_view setUri:next.uri.empty() ? nil : [NSString stringWithUTF8String:next.uri.c_str()]];
  [super updateProps:props oldProps:oldProps];
}

- (void)prepareForRecycle
{
  [super prepareForRecycle];
  [_view setUri:nil];
}

@end

// React Native before 0.77 looks the component up by this name.
Class<RCTComponentViewProtocol> TextExtractorViewCls(void)
{
  return RNTEComponentView.class;
}
