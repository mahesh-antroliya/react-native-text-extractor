# react-native-text-extractor

React Native OCR library to select, copy and extract text from images on iOS and Android. Let people select text right on the image, or read it with one function call. It runs on the device, using Apple's Live Text and Vision on iOS and Google ML Kit text recognition on Android.

<img src="https://raw.githubusercontent.com/mahesh-antroliya/react-native-text-extractor/main/docs/demo.gif" width="360" alt="Screen recording on iOS: a word in a photo of a tilted poster is long-pressed, the selection is dragged wider and copied, then an email address is selected and Open is chosen from the menu" />

<sub>Recorded on the iOS simulator with React Native 0.89 (example/App.js).</sub>

- **`<SelectableImage>`**: an image whose text can be long-pressed, selected and copied, even when the photo is tilted. Links, emails and phone numbers are tappable, and the selection menu has **Open** for them.
- **`extractText()`**: returns the text and where each line is.
- **Many languages**: Latin, Chinese, Japanese, Korean and Devanagari scripts, detected automatically.
- **On the device**: images are never uploaded.
- **Works with React Native CLI**: Expo is not needed.

## Install

With npm:

```sh
npm install react-native-text-extractor
```

Or with Yarn:

```sh
yarn add react-native-text-extractor
```

If your iOS app uses CocoaPods, run `pod install` in the `ios` folder. Then rebuild the app.

Needs React Native 0.76 or later with the New Architecture. In Expo, use a development build; it does not run in Expo Go.

| | Android | iOS |
|---|---|---|
| `extractText()`, tappable links | 7 (API 24) | 15.1 |
| Selecting and copying | 7 (API 24) | 16, on devices with Live Text (iPhone XS and later) |
| `onSelectionChange`, **Open** in the menu | 7 (API 24) | 17 |

## Select and copy text in an image

```tsx
import { SelectableImage } from 'react-native-text-extractor';

<SelectableImage
  source={{ uri: message.photo }}
  style={{ width: 300, height: 400 }}
  onCopy={(text) => showToast('Copied')}
/>;
```

On Android:

<img src="https://raw.githubusercontent.com/mahesh-antroliya/react-native-text-extractor/main/docs/select.png" width="320" alt="A word selected in a photo of a tilted poster, with a Copy menu above it" />

| Prop | Default | |
|---|---|---|
| `source` | | A uri string, `{ uri }` or `require('./photo.png')`. Request headers are not supported yet. |
| `style` | | Give it a size, as you would an `Image`. |
| `script` | `'auto'` | Which writing the image uses. See [Languages](#languages). |
| `resizeMode` | `'contain'` | `'contain'`, `'cover'` or `'stretch'` |
| `selectable` | `true` | Long-press to select text |
| `links` | `true` | Make `http(s)` and `www.` links, emails and phone numbers with a country code tappable |
| `selectionColor` | blue | |
| `onTextExtracted(text)` | | The image has been read. `text` is empty if there is none. |
| `onSelectionChange(text)` | | Empty when the selection is cleared |
| `onCopy(text)` | | |
| `onLinkPress({ type, text, url })` | opens the link | A link was tapped, or **Open** was chosen. `type` is `'url'`, `'email'` or `'phone'` |
| `onError({ code, message })` | | See the codes below |

It also takes the usual `View` props. Screen readers read out the text in the image unless you set `accessibilityLabel`.

## Extract text from an image (OCR)

```ts
import { extractText } from 'react-native-text-extractor';

const { text, lines, width, height } = await extractText(photo.uri);
```

- `text` is everything in reading order. Cells in the same row of a table or receipt are separated by tabs.
- `lines` is an array of `{ text, corners }`. The corners are in pixels of the image that was read, whose size is `width` × `height`. Images over 2048 pixels are scaled down first.

It accepts the same sources as `SelectableImage`. To name the [script](#languages), pass it as an option: `extractText(photo.uri, { script: 'devanagari' })`.

It rejects with one of these codes:

| Code | Meaning |
|---|---|
| `E_IMAGE` | The image could not be found, loaded or decoded |
| `E_MODEL` | The script cannot be read here: on Android its model could not be downloaded or was left out of the app, on iOS the system version is too old |
| `E_TEXT` | The text could not be read |
| `E_UNAVAILABLE` | The app has not been rebuilt since installing |

`isTextExtractorAvailable` tells you up front whether this build can read text.

## Languages

| `script` | Languages | Android | iOS |
|---|---|---|---|
| `'latin'` | English, Spanish, French, German, Italian and others | ✅ | ✅ |
| `'chinese'` | Simplified and Traditional Chinese | ✅ | ✅ |
| `'japanese'` | Japanese (Hiragana, Katakana, Kanji) | ✅ | ✅ 16+ |
| `'korean'` | Korean (Hangul) | ✅ | ✅ 16+ |
| `'devanagari'` | Hindi, Marathi, Nepali, Sanskrit | ✅ | ✅ recent versions |

- With the default, `'auto'`, you do not need to choose. Every script also reads English next to it.
- **On Android**, `'auto'` reads the image with every model and keeps the best result. If you know the script, naming it is several times faster.
- **On iOS**, what can be read depends on the system version, and `'auto'` needs iOS 16. Naming a script that the phone cannot read rejects with `E_MODEL`. Devanagari was tested on iOS 27.
- An image that mixes two of the non-Latin scripts, such as Hindi and Japanese, is read as only one of them on Android.
- Other scripts, such as Arabic, Gujarati, Tamil or Thai, are not supported on both platforms.

## Where the Android model comes from

iOS has text reading built in, so there is nothing to download. On Android, the text models are by default downloaded once by Google Play services, which adds about 1 MB to your app. The first image may need a connection. To have them ready earlier, ask for them at install time in `AndroidManifest.xml`, inside `<application>`:

```xml
<meta-data android:name="com.google.mlkit.vision.DEPENDENCIES" android:value="ocr,ocr_chinese,ocr_devanagari,ocr_japanese,ocr_korean" />
```

To support phones without Google Play services, ship the models inside the app instead. For one processor type this adds about 16 MB to an APK with every script, or about 13 MB with Latin only. In `android/gradle.properties`:

```properties
TextExtractor_bundledModel=true
```

To leave out scripts you do not need, list the ones to keep. This means fewer downloads, and makes `'auto'` faster:

```properties
TextExtractor_scripts=latin,devanagari
```

## Good to know

- Text written from top to bottom, as in some Japanese books, is not supported.
- On iOS, `ph://` photo library addresses are not supported. Pass the `file://` address your image picker gives you.
- Recognition is not perfect. Let people check anything important, such as totals and account numbers.
- Links can be misread too: one wrong letter opens a different site. If that matters in your app, use `onLinkPress` to show `link.url` and ask before opening it.
- Paragraphs side by side are kept apart, but complicated page layouts can still come out in the wrong order.

## FAQ

### How do I select and copy text from an image in React Native?

Use [`<SelectableImage>`](#select-and-copy-text-in-an-image) in place of `Image`. People long-press a word, drag to select more, and copy it.

### Does it bring Live Text to Android?

It gives you a similar experience. Live Text itself is Apple's and only runs on iOS. On Android, this library finds the text with ML Kit and adds its own selection, copy menu and tappable links.

### Can I use it for OCR without showing the image?

Yes. [`extractText()`](#extract-text-from-an-image-ocr) takes an image and returns its text and the position of each line, with no component on screen.

### Does it work offline?

Yes on iOS. On Android, the text models are downloaded once, then it works offline. To avoid the download, [ship the models inside the app](#where-the-android-model-comes-from).

### Does it work with Expo?

Yes, in a development build. It does not run in Expo Go.

### Can it read text from a live camera or a PDF?

No, it reads still images. Take a photo first, or turn the PDF page into an image, then pass that in.

## License

MIT
