import React, { useState } from 'react';
import { ScrollView, StyleSheet, Text, View } from 'react-native';
import { SelectableImage, extractText } from 'react-native-text-extractor';

// Replace these with any photo or screenshot of your own.
const POSTER = require('./poster.jpg');
const RECEIPT = require('./receipt.png');

export default function App() {
  const [status, setStatus] = useState('Long-press any text in the pictures');
  const [plain, setPlain] = useState('');

  return (
    <View style={styles.screen}>
      <Text style={styles.status} numberOfLines={2}>{status}</Text>
      <ScrollView contentContainerStyle={styles.content}>
        <SelectableImage
          source={POSTER}
          style={styles.poster}
          onSelectionChange={(text) => text && setStatus(`Selected: ${text}`)}
          onCopy={(text) => setStatus(`Copied: ${text}`)}
          onLinkPress={(link) => setStatus(`Link: ${link.url}`)}
          onError={(error) => setStatus(`${error.code}: ${error.message}`)}
        />
        <SelectableImage
          source={RECEIPT}
          style={styles.receipt}
          selectionColor="#0a8f5b"
          onCopy={(text) => setStatus(`Copied: ${text}`)}
        />
        <Text
          style={styles.button}
          onPress={() =>
            extractText(RECEIPT).then(
              (result) => setPlain(result.text),
              (error) => setPlain(`${error.code}: ${error.message}`),
            )
          }>
          Read the receipt with extractText()
        </Text>
        <Text>{plain}</Text>
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: '#eef0ee', paddingTop: 48 },
  status: { paddingHorizontal: 16, height: 56, fontSize: 16, color: '#1c2620' },
  content: { padding: 16, gap: 16 },
  poster: { width: '100%', aspectRatio: 1 },
  receipt: { width: '100%', aspectRatio: 0.9 },
  button: { color: '#0a6e47', fontSize: 16, fontWeight: '600', paddingVertical: 12 },
});
