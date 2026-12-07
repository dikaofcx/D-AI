# Provider and Model System

## Provider targets

- OpenAI
- Anthropic
- Google Gemini
- OpenRouter
- OpenAI-compatible endpoints
- Custom endpoints
- Local model endpoints

Implementasikan adapter terpisah. Jangan menganggap semua API kompatibel hanya karena menerima HTTP JSON.

## Provider configuration

- provider ID;
- display name;
- base URL;
- endpoint path;
- API key reference;
- custom headers;
- timeout;
- streaming capability;
- enabled state.

## Model configuration

- model ID/name;
- provider ID;
- capability flags;
- vision support;
- tool calling support;
- context metadata jika tersedia;
- default task category.

## Routing

Pilih model berdasarkan task:
- general reasoning;
- vision/screen analysis;
- translation;
- lightweight command;
- complex planning.

Fallback hanya boleh dilakukan jika konfigurasi mengizinkan dan request aman untuk diulang.

## Connection testing

- validasi konfigurasi;
- lakukan request ringan yang sesuai provider;
- tampilkan status dan pesan error yang aman;
- jangan menampilkan API key;
- jangan menyimpan response sensitif tanpa kebutuhan.

## Credential handling

Simpan secret menggunakan Android Keystore-backed encryption. Rust core menerima credential hanya saat diperlukan dan tidak mencatatnya.
