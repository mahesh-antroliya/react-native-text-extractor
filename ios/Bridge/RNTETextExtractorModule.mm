#import "RNTETextExtractorModule.h"

#import <React/RCTUtils.h>
#import <TextExtractorSpec/TextExtractorSpec.h>

#import "RNTECore.h"

void RNTEConnectPackedImages(void)
{
  static dispatch_once_t once;
  dispatch_once(&once, ^{
    RNTETextExtractor.packedImage = ^UIImage *(NSURL *url) {
      return RCTImageFromLocalAssetURL(url);
    };
  });
}

@interface RNTETextExtractorModule () <NativeTextExtractorSpec>
@end

@implementation RNTETextExtractorModule

RCT_EXPORT_MODULE(TextExtractor)

- (instancetype)init
{
  if (self = [super init]) {
    RNTEConnectPackedImages();
  }
  return self;
}

- (void)extractText:(NSString *)uri
             script:(NSString *)script
            resolve:(RCTPromiseResolveBlock)resolve
             reject:(RCTPromiseRejectBlock)reject
{
  [RNTETextExtractor extract:uri
                      script:script
                  completion:^(NSDictionary *result, NSString *code, NSString *message) {
                    if (result) {
                      resolve(result);
                    } else {
                      reject(code, message, nil);
                    }
                  }];
}

- (std::shared_ptr<facebook::react::TurboModule>)getTurboModule:
    (const facebook::react::ObjCTurboModule::InitParams &)params
{
  return std::make_shared<facebook::react::NativeTextExtractorSpecJSI>(params);
}

@end
