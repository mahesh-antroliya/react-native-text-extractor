import { Image } from 'react-native';
import type { ImageSourcePropType } from 'react-native';

/** A uri string, `{ uri }` or `require('./photo.png')`. */
export type TextImageSource = string | ImageSourcePropType;

export function toUri(source: TextImageSource | null | undefined): string | undefined {
  if (!source) return undefined;
  if (typeof source === 'string') return source;
  const single = Array.isArray(source) ? source[0] : source;
  return (single && Image.resolveAssetSource(single)?.uri) || undefined;
}
