# Technology Stack

## Android layer

| Teknologi | Tanggung jawab |
|---|---|
| Kotlin | Android integration dan application logic |
| Jetpack Compose | UI |
| Android SDK | Platform APIs |
| WindowManager | Floating overlay |
| AccessibilityService | Observasi struktur UI dan interaksi yang diizinkan |
| MediaProjection | Screen capture dengan persetujuan sistem |
| Room | Database lokal |
| Android Keystore | Proteksi credential |
| Coroutines | Async work |
| JNI | Kotlin–Rust bridge |

## Rust core

| Crate/teknologi | Tanggung jawab |
|---|---|
| Tokio | Async runtime |
| Serde | Serialization |
| Reqwest | HTTP provider client |
| Tracing | Structured logging |
| rusqlite atau SQLx | Database access jika dibutuhkan |
| UniFFI atau JNI | FFI boundary |

Pilih satu strategi FFI utama setelah membuat spike/prototype kecil. Jangan menggabungkan beberapa bridge tanpa kebutuhan.

## Build

- Gradle Kotlin DSL.
- Cargo.
- Android NDK.
- CMake hanya bila diperlukan oleh native dependency.
- GitHub Actions untuk CI.

## Prinsip pemilihan dependency

- Pilih dependency aktif dan kompatibel.
- Kunci versi dependency.
- Hindari dependency duplikat.
- Dokumentasikan alasan dependency native.
- Audit lisensi dan ukuran binary.
