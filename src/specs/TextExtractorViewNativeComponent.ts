import type { ColorValue, HostComponent, ViewProps } from 'react-native';
import type { DirectEventHandler, WithDefault } from 'react-native/Libraries/Types/CodegenTypes';
import codegenNativeComponent from 'react-native/Libraries/Utilities/codegenNativeComponent';

type TextEvent = Readonly<{ text: string }>;

type LinkEvent = Readonly<{ type: string; text: string; url: string }>;

type ErrorEvent = Readonly<{ code: string; message: string }>;

export interface NativeProps extends ViewProps {
  uri?: string;
  script?: WithDefault<'auto' | 'latin' | 'chinese' | 'japanese' | 'korean' | 'devanagari', 'auto'>;
  resizeMode?: WithDefault<'contain' | 'cover' | 'stretch', 'contain'>;
  selectable?: WithDefault<boolean, true>;
  links?: WithDefault<boolean, true>;
  selectionColor?: ColorValue;
  onTextExtracted?: DirectEventHandler<TextEvent>;
  onSelectionChange?: DirectEventHandler<TextEvent>;
  onTextCopied?: DirectEventHandler<TextEvent>;
  onLinkPress?: DirectEventHandler<LinkEvent>;
  onExtractError?: DirectEventHandler<ErrorEvent>;
}

export default codegenNativeComponent<NativeProps>('TextExtractorView') as HostComponent<NativeProps>;
