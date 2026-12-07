# Translation Engine

## Features

- Source language auto-detection.
- Target language selection.
- OCR/accessibility text input.
- Translation provider routing.
- Overlay presentation.
- Incremental updates.
- Translation cache.
- Translation history.
- Pause/stop controls.

## Pipeline

Observe relevant text -> detect language -> deduplicate -> translate -> render overlay -> update when content changes.

## Requirements

- Hindari request berulang untuk teks identik.
- Sediakan pilihan bahasa.
- Tampilkan original dan translated text.
- Tangani teks yang terpotong atau OCR confidence rendah.
- Jangan menerjemahkan secure content yang tidak dapat diakses.
- Capture hanya saat translation mode aktif.
