import { TurboModuleRegistry } from 'react-native';
import type { TurboModule } from 'react-native';

export type NativePoint = { x: number; y: number };

export type NativeLine = { text: string; corners: Array<NativePoint> };

export type NativeResult = {
  text: string;
  width: number;
  height: number;
  lines: Array<NativeLine>;
};

export interface Spec extends TurboModule {
  extractText(uri: string, script: string): Promise<NativeResult>;
}

export default TurboModuleRegistry.get<Spec>('TextExtractor');
