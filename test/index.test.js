// Runs the real JavaScript with a stand-in for react-native and its native side.
const { test } = require('node:test');
const assert = require('node:assert/strict');
const Module = require('node:module');
const React = require('react');
const { act, create } = require('react-test-renderer');

globalThis.IS_REACT_ACT_ENVIRONMENT = true;
const h = React.createElement;
const load = Module._load;

/** Loads a fresh copy of the library, with or without the native module. */
function setup(native) {
  const opened = [];
  const reactNative = {
    View: 'View',
    StyleSheet: { create: (s) => s, absoluteFill: {} },
    Linking: { openURL: async (url) => void opened.push(url) },
    TurboModuleRegistry: { get: () => native },
  };
  const Image = (props) => h('Image', props);
  Image.resolveAssetSource = (s) => (typeof s === 'number' ? { uri: `asset_${s}` } : s);
  reactNative.Image = Image;
  Module._load = (request, ...args) => {
    if (request === 'react-native') return reactNative;
    if (request.endsWith('codegenNativeComponent')) return { __esModule: true, default: (name) => name };
    return load(request, ...args);
  };
  for (const key of Object.keys(require.cache)) if (key.includes('/lib/') && !key.includes('node_modules')) delete require.cache[key];
  try {
    return { ...require('../lib'), opened };
  } finally {
    Module._load = load;
  }
}

function mount(element) {
  let root;
  act(() => void (root = create(element)));
  return root;
}

const fake = () => {
  const uris = [];
  const scripts = [];
  return { uris, scripts, extractText: async (uri, script) => (uris.push(uri), scripts.push(script), { text: 'Hi', lines: [], width: 1, height: 1 }) };
};
const fire = (root, name, nativeEvent) =>
  act(() => root.root.findByType('TextExtractorView').props[name]({ nativeEvent }));

test('extractText accepts a string, a uri object and a required image', async () => {
  const native = fake();
  const { extractText } = setup(native);
  await extractText('file:///a.png');
  await extractText({ uri: 'https://example.com/b.png' });
  await extractText([{ uri: 'c.png' }]);
  assert.equal((await extractText(7)).text, 'Hi');
  assert.deepEqual(native.uris, ['file:///a.png', 'https://example.com/b.png', 'c.png', 'asset_7']);
});

test('the script is detected unless the app names it', async () => {
  const native = fake();
  const { extractText, SelectableImage } = setup(native);
  await extractText('a.png');
  await extractText('a.png', { script: 'devanagari' });
  assert.deepEqual(native.scripts, ['auto', 'devanagari']);
  const script = (props) => mount(h(SelectableImage, { source: 'a.png', ...props })).root.findByType('TextExtractorView').props.script;
  assert.equal(script(), 'auto');
  assert.equal(script({ script: 'korean' }), 'korean');
});

test('extractText rejects clearly without a source or without native code', async () => {
  await assert.rejects(setup(fake()).extractText({}), { code: 'E_IMAGE' });
  await assert.rejects(setup(fake()).extractText(''), { code: 'E_IMAGE' });
  const missing = setup(null);
  assert.equal(missing.isTextExtractorAvailable, false);
  await assert.rejects(missing.extractText('a.png'), { code: 'E_UNAVAILABLE', message: /iOS and Android/ });
});

test('SelectableImage falls back to a plain image where it cannot read text', () => {
  const { SelectableImage } = setup(null);
  const root = mount(h(SelectableImage, { source: 'a.png', resizeMode: 'cover', testID: 'x', onCopy() {} }));
  const { props } = root.root.findByType('Image');
  assert.deepEqual(props.source, { uri: 'a.png' });
  assert.equal(props.resizeMode, 'cover');
  assert.equal(props.testID, 'x');
  assert.equal('onCopy' in props, false);
});

test('SelectableImage reads its text to screen readers, but not for a new image', () => {
  const { SelectableImage } = setup(fake());
  const texts = [];
  const element = (source, extra) => h(SelectableImage, { source, onTextExtracted: (t) => texts.push(t), ...extra });
  const root = mount(element('a.png'));
  const label = () => root.root.findByType('View').props.accessibilityLabel;
  assert.equal(label(), undefined);
  fire(root, 'onTextExtracted', { text: 'LOST CAT' });
  assert.equal(label(), 'LOST CAT');
  assert.deepEqual(texts, ['LOST CAT']);
  act(() => root.update(element('b.png')));
  assert.equal(label(), undefined);
  act(() => root.update(element('a.png', { accessibilityLabel: 'A poster' })));
  assert.equal(label(), 'A poster');
});

test('links open by default and can be handled by the app', () => {
  const { SelectableImage, opened } = setup(fake());
  const link = { type: 'email', text: 'a@b.co', url: 'mailto:a@b.co' };
  fire(mount(h(SelectableImage, { source: 'a.png' })), 'onLinkPress', { ...link, target: 3 });
  assert.deepEqual(opened, ['mailto:a@b.co']);
  const seen = [];
  fire(mount(h(SelectableImage, { source: 'a.png', onLinkPress: (l) => seen.push(l) })), 'onLinkPress', { ...link, target: 3 });
  assert.deepEqual(seen, [link]);
  assert.equal(opened.length, 1);
});

test('selection, copy and errors reach the app as plain values', () => {
  const { SelectableImage } = setup(fake());
  const seen = [];
  const root = mount(
    h(SelectableImage, {
      source: 'a.png',
      onSelectionChange: (t) => seen.push(['select', t]),
      onCopy: (t) => seen.push(['copy', t]),
      onError: (e) => seen.push(['error', e]),
    }),
  );
  fire(root, 'onSelectionChange', { text: 'CAT' });
  fire(root, 'onTextCopied', { text: 'CAT' });
  fire(root, 'onExtractError', { code: 'E_MODEL', message: 'No model', target: 3 });
  assert.deepEqual(seen, [['select', 'CAT'], ['copy', 'CAT'], ['error', { code: 'E_MODEL', message: 'No model' }]]);
});
