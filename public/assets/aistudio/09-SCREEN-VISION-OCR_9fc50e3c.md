# Screen Vision and OCR

## Input sources

- Accessibility node tree jika tersedia.
- MediaProjection screenshot setelah consent.
- OCR result.
- App/window metadata yang tersedia secara sah.

## Pipeline

1. Check active task.
2. Check capture permission.
3. Obtain relevant observation.
4. Extract accessibility text and node metadata.
5. Run OCR when needed.
6. Normalize text and bounds.
7. Build structured observation.
8. Send minimum required context to selected model.
9. Return grounded analysis with confidence/uncertainty.

## Observation schema

Minimal:
- observation ID;
- timestamp;
- display dimensions;
- source types;
- visible text items;
- element bounds;
- content descriptions;
- package/window context when available;
- capture limitations.

## Reliability

- Coordinate mapping harus memperhitungkan density dan orientation.
- UI dapat berubah antara observation dan action.
- Lakukan re-observation sebelum action jika konteks sudah stale.
- Jangan mengklaim semua screen dapat dibaca.
- Hormati secure windows dan protected content.
