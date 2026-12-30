// The Swift classes in ios/Core, written out by hand. Swift Package Manager and CocoaPods expose
// Swift to Objective-C++ in different ways; this works with both. Keep it in step with the Swift.
#import <UIKit/UIKit.h>

NS_ASSUME_NONNULL_BEGIN

@interface RNTETextExtractor : NSObject
@property (class, nonatomic, copy, nullable) UIImage *_Nullable (^packedImage)(NSURL *url);
+ (void)extract:(NSString *)uri
         script:(NSString *)script
     completion:(void (^)(NSDictionary<NSString *, id> *_Nullable result,
                          NSString *_Nullable code,
                          NSString *_Nullable message))completion;
@end

@interface RNTESelectableImageView : UIView
@property (nonatomic, copy, nullable) void (^onText)(NSString *text);
@property (nonatomic, copy, nullable) void (^onSelection)(NSString *text);
@property (nonatomic, copy, nullable) void (^onCopy)(NSString *text);
@property (nonatomic, copy, nullable) void (^onLink)(NSString *type, NSString *text, NSString *url);
@property (nonatomic, copy, nullable) void (^onError)(NSString *code, NSString *message);
- (void)setUri:(nullable NSString *)uri;
- (void)setScript:(NSString *)script;
- (void)setResizeMode:(NSString *)resizeMode;
- (void)setSelectable:(BOOL)selectable;
- (void)setLinks:(BOOL)links;
- (void)setSelectionColor:(nullable UIColor *)color;
@end

/// Lets the Swift code find images that React Native packed into the app.
void RNTEConnectPackedImages(void);

NS_ASSUME_NONNULL_END
