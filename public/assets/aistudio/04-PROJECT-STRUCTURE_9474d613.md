# Project Structure

Struktur awal yang disarankan:

```text
DAI/
├── android/
│   ├── app/
│   │   ├── src/main/
│   │   │   ├── java/.../dai/
│   │   │   │   ├── MainActivity.kt
│   │   │   │   ├── app/
│   │   │   │   ├── navigation/
│   │   │   │   ├── ui/
│   │   │   │   ├── overlay/
│   │   │   │   ├── accessibility/
│   │   │   │   ├── capture/
│   │   │   │   ├── browser/
│   │   │   │   ├── permissions/
│   │   │   │   ├── data/
│   │   │   │   └── bridge/
│   │   │   └── AndroidManifest.xml
│   │   └── build.gradle.kts
│   └── build.gradle.kts
├── core/
│   ├── Cargo.toml
│   └── src/
│       ├── lib.rs
│       ├── agent/
│       ├── planner/
│       ├── executor/
│       ├── observation/
│       ├── providers/
│       ├── browser/
│       ├── translation/
│       ├── memory/
│       ├── workflows/
│       ├── validator/
│       └── events/
├── bridge/
│   └── jni/
├── shared/
│   └── protocol/
├── docs/
├── scripts/
├── tests/
├── Cargo.toml
├── settings.gradle.kts
└── README.md
```

## Aturan struktur

- Package Kotlin mengikuti feature/module boundaries.
- Setiap feature memiliki UI, state, dan domain logic yang jelas.
- Rust module memiliki public API minimal.
- Hindari circular dependency.
- Jangan membuat file raksasa yang memuat banyak tanggung jawab.
- Tambahkan file hanya ketika ada implementasi nyata; struktur di atas adalah target organisasi, bukan kewajiban membuat file kosong.
