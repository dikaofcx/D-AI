# Acceptance Criteria

## Product
- Branding konsisten: D.A.I — Dika Artificial Intelligence.
- Semua halaman utama memiliki navigasi dan state yang berfungsi.
- Tidak ada tombol utama yang hanya dekoratif.

## Overlay and Android
- Overlay dapat dimunculkan, dipindahkan, diperluas, diperkecil, dan ditutup.
- Permission dicabut ditangani dengan aman.
- Capture berhenti ketika sesi atau izin berakhir.

## Agent
- Instruksi dapat diparse menjadi task.
- Planner menghasilkan langkah terstruktur.
- Action divalidasi sebelum eksekusi.
- Executor mengembalikan hasil nyata.
- Verifier tidak menandai sukses tanpa bukti.
- Pause, resume, cancel, dan emergency stop berfungsi.

## AI integration
- Provider dapat ditambah, diedit, dihapus.
- Credential terlindungi.
- Connection test menampilkan hasil nyata.
- Model routing menghormati capability provider.

## Features
- OCR dan screen observation bekerja pada konteks yang didukung.
- Browser agent bekerja pada browser adapter yang didukung.
- Translation pipeline bekerja.
- Memory dan history tersimpan.
- Workflow dapat divalidasi dan dijalankan.

## Quality
- Unit dan integration tests tersedia.
- Build Android berhasil.
- Rust tests berhasil.
- ABI output diverifikasi.
- Limitasi perangkat/OS didokumentasikan.
- Tidak ada critical crash yang diketahui pada test matrix.

## Release
- Source code lengkap.
- APK debug/release.
- ABI verification report.
- Test report.
- README dan installation guide.

**Definition of done:** seluruh kriteria yang relevan sudah diimplementasikan dan diuji. Item yang belum diuji harus ditandai belum terverifikasi, bukan diklaim selesai.
