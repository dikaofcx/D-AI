# Master Instructions untuk Coding Agent

## Misi

Bangun aplikasi Android bernama **D.A.I — Dika Artificial Intelligence** berdasarkan seluruh spesifikasi dalam folder ini.

Produk akhir harus berupa aplikasi yang benar-benar dapat dibangun dan diuji, bukan sekadar desain, dokumentasi, atau mockup.

## Urutan membaca

1. `01-PRODUCT-SCOPE.md`
2. `02-TECH-STACK.md`
3. `03-ARCHITECTURE.md`
4. `04-PROJECT-STRUCTURE.md`
5. Seluruh dokumen fitur `05` sampai `13`
6. `14-COMPATIBILITY-BUILD.md`
7. `15-TESTING-QA.md`
8. `16-IMPLEMENTATION-ROADMAP.md`
9. `17-ACCEPTANCE-CRITERIA.md`

## Cara kerja wajib

1. Periksa repository dan lingkungan sebelum mengubah apa pun.
2. Buat atau sesuaikan struktur project berdasarkan spesifikasi.
3. Implementasikan satu fase pada satu waktu.
4. Setelah tiap fase, jalankan build dan test yang relevan.
5. Perbaiki error sebelum lanjut.
6. Jangan menghapus fitur yang sudah berfungsi tanpa alasan teknis.
7. Perbarui dokumentasi ketika implementasi berubah.
8. Buat commit yang jelas setelah fase lolos quality gate.
9. Jika ada hambatan, jelaskan bukti dan dampaknya; lanjutkan pekerjaan independen yang masih bisa dilakukan.
10. Jangan menyatakan kompatibel dengan perangkat/versi Android yang belum diuji.

## Aturan implementasi

- Kotlin menangani integrasi Android dan UI.
- Rust menangani orchestration dan core agent logic.
- Komunikasi Kotlin–Rust menggunakan interface terdefinisi dan typed messages.
- Semua interaksi layar harus menggunakan API Android yang sah dan izin yang diberikan pengguna.
- Setelah onboarding dan izin tersedia, task biasa dapat berjalan otomatis tanpa approval untuk setiap klik.
- Konfirmasi tetap diperlukan untuk tindakan sensitif atau tindakan yang diwajibkan sistem.
- Jangan menyembunyikan automation dari aplikasi, memalsukan identitas proses, atau mengakali proteksi aplikasi.
- Jangan mengirim screenshot atau data sensitif ke provider tanpa dasar izin dan konfigurasi yang jelas.

## Laporan setiap fase

Laporkan:
- Fitur yang benar-benar selesai.
- File baru dan file yang diubah.
- Perintah build/test yang dijalankan.
- Hasil test aktual.
- Bug tersisa dan batasan.
- Commit hash.
- Fase berikutnya.

## Deliverables

- Source Android Kotlin.
- Rust core.
- JNI bridge.
- UI lengkap.
- Floating overlay.
- Provider/model manager.
- Screen observation dan OCR.
- Agent planner/executor.
- Browser integration.
- Translation.
- Memory dan workflows.
- Test suite.
- Dokumentasi.
- APK untuk ABI yang berhasil dibangun.
