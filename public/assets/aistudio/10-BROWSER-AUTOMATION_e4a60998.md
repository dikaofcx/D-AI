# Browser Automation

## Goals

D.A.I dapat membantu navigasi dan pekerjaan web pada browser yang didukung.

## Capabilities

- Open URL.
- Navigate.
- Read accessible page content.
- Extract relevant information.
- Scroll.
- Interact with supported elements.
- Fill ordinary form fields.
- Detect page navigation and loading.
- Verify outcomes.
- Recover from recoverable failures.

## Adapter model

Gunakan interface browser adapter agar implementasi internal WebView dan integrasi browser eksternal tidak tercampur.

## Internal browser

Jika menggunakan WebView:
- isolasi session;
- kelola cookies sesuai pilihan pengguna;
- tampilkan URL/domain;
- sediakan kontrol navigation;
- jangan mengekspos JavaScript bridge yang tidak diperlukan;
- validasi komunikasi web-to-native.

## External browser

Gunakan accessibility interaction hanya jika browser mengekspos elemen yang dibutuhkan dan pengguna telah memberikan izin.

## Safety and correctness

- Jangan bypass login, CAPTCHA, paywall, atau proteksi.
- Jangan mengirim form berdampak tinggi tanpa konfirmasi yang sesuai.
- Jangan mengulang submit ketika hasil request belum pasti.
- Simpan bukti verifikasi task secara minimal.
