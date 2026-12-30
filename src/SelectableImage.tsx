import { useState } from 'react';
import { Image, Linking, StyleSheet, View } from 'react-native';
import type { ColorValue, ImageStyle, StyleProp, ViewProps, ViewStyle } from 'react-native';
import { isTextExtractorAvailable } from './extractText';
import type { TextErrorCode, TextScript } from './extractText';
import { toUri } from './source';
import type { TextImageSource } from './source';
import TextExtractorView from './specs/TextExtractorViewNativeComponent';

export interface ImageLink {
  type: 'url' | 'email' | 'phone';
  /** As written in the image. */
  text: string;
  /** Ready to open: `https:`, `mailto:` or `tel:`. */
  url: string;
}

export interface SelectableImageProps extends Omit<ViewProps, 'children' | 'style'> {
  source: TextImageSource;
  style?: StyleProp<ViewStyle>;
  /** Which writing the image uses. Default `auto`. Naming it is faster on Android. */
  script?: TextScript;
  /** Default `contain`. */
  resizeMode?: 'contain' | 'cover' | 'stretch';
  /** Long-press to select text. Default true. Needs iOS 16 on iPhone. */
  selectable?: boolean;
  /** Make links, emails and phone numbers with a country code tappable. Default true. */
  links?: boolean;
  selectionColor?: ColorValue;
  /** Called once the image has been read. `text` is empty if there is none. */
  onTextExtracted?: (text: string) => void;
  /** Called as the selection changes, with an empty string when it is cleared. Needs iOS 17 on iPhone. */
  onSelectionChange?: (text: string) => void;
  onCopy?: (text: string) => void;
  /** A link was tapped, or Open was chosen for a selected link. Replaces the default, which opens it. */
  onLinkPress?: (link: ImageLink) => void;
  onError?: (error: { code: TextErrorCode; message: string }) => void;
}

const openLink = (link: ImageLink) => {
  Linking.openURL(link.url).catch(() => {});
};

/** An image whose text can be selected, copied and tapped. */
export function SelectableImage({
  source,
  style,
  script = 'auto',
  resizeMode = 'contain',
  selectable = true,
  links = true,
  selectionColor,
  accessibilityLabel,
  onTextExtracted,
  onSelectionChange,
  onCopy,
  onLinkPress = openLink,
  onError,
  ...rest
}: SelectableImageProps) {
  const uri = toUri(source);
  const [read, setRead] = useState<{ uri?: string; text: string }>({ text: '' });

  if (!isTextExtractorAvailable) {
    // Still show the picture where the native part is missing.
    return (
      <Image
        {...rest}
        accessibilityLabel={accessibilityLabel}
        source={typeof source === 'string' ? { uri: source } : source}
        style={style as StyleProp<ImageStyle>}
        resizeMode={resizeMode}
      />
    );
  }

  // Screen readers get the text in the image unless the app describes it.
  const label = accessibilityLabel ?? ((read.uri === uri && read.text) || undefined);
  return (
    // The outer view handles borders and rounded corners, which clip the picture.
    <View
      accessible
      accessibilityRole="image"
      {...rest}
      accessibilityLabel={label}
      style={[styles.clip, style]}
    >
      <TextExtractorView
        style={StyleSheet.absoluteFill}
        uri={uri}
        script={script}
        resizeMode={resizeMode}
        selectable={selectable}
        links={links}
        selectionColor={selectionColor}
        onTextExtracted={({ nativeEvent: { text } }) => {
          setRead({ uri, text });
          onTextExtracted?.(text);
        }}
        onSelectionChange={({ nativeEvent }) => onSelectionChange?.(nativeEvent.text)}
        onTextCopied={({ nativeEvent }) => onCopy?.(nativeEvent.text)}
        onLinkPress={({ nativeEvent: { type, text, url } }) =>
          onLinkPress({ type: type as ImageLink['type'], text, url })
        }
        onExtractError={({ nativeEvent: { code, message } }) =>
          onError?.({ code: code as TextErrorCode, message })
        }
      />
    </View>
  );
}

const styles = StyleSheet.create({ clip: { overflow: 'hidden' } });
