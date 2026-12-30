import NativeTextExtractor from './specs/NativeTextExtractor';
import { toUri } from './source';
import type { TextImageSource } from './source';

export type TextErrorCode =
  /** The image could not be found, loaded or decoded. */
  | 'E_IMAGE'
  /** The script cannot be read here: its model is missing, or this iOS version is too old. */
  | 'E_MODEL'
  /** The text could not be read. */
  | 'E_TEXT'
  /** This platform is not supported, or the app has not been rebuilt since installing. */
  | 'E_UNAVAILABLE';

/** `auto` works out which one an image uses. All of them also read English. */
export type TextScript = 'auto' | 'latin' | 'chinese' | 'japanese' | 'korean' | 'devanagari';

export interface ExtractOptions {
  /** Default `auto`. Naming the script is faster on Android. */
  script?: TextScript;
}

export interface Point {
  x: number;
  y: number;
}

export interface ExtractedLine {
  text: string;
  /** Top left, top right, bottom right, bottom left. The text may be tilted. */
  corners: Point[];
}

export interface ExtractedText {
  /** Everything in reading order. Cells in the same row are separated by tabs. */
  text: string;
  lines: ExtractedLine[];
  /** Size of the image that was read; `corners` use the same pixels. */
  width: number;
  height: number;
}

/** True when this build of the app can read text from images. */
export const isTextExtractorAvailable = NativeTextExtractor != null;

export function unavailable(): Error & { code: TextErrorCode } {
  return Object.assign(
    new Error(
      'react-native-text-extractor is not available. It supports iOS and Android. Rebuild the app after installing the package.',
    ),
    { code: 'E_UNAVAILABLE' as const },
  );
}

/** Reads the text in an image, on the device. */
export async function extractText(
  source: TextImageSource,
  { script = 'auto' }: ExtractOptions = {},
): Promise<ExtractedText> {
  if (!NativeTextExtractor) throw unavailable();
  const uri = toUri(source);
  if (!uri) {
    throw Object.assign(new Error('extractText needs an image source'), { code: 'E_IMAGE' as const });
  }
  return NativeTextExtractor.extractText(uri, script);
}
