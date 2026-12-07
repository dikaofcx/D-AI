# D.A.I — Dika Artificial Intelligence

Dokumentasi spesifikasi dan instruksi implementasi untuk membangun D.A.I, autonomous AI agent Android.

> **Nama resmi:** D.A.I  
> **Kepanjangan:** Dika Artificial Intelligence  
> **Platform:** Android 10–17  
> **Teknologi utama:** Kotlin + Rust  
> **ABI utama:** `armeabi-v7a`, `arm64-v8a`

## Cara menggunakan paket ini

Kirim folder atau ZIP ini ke coding agent sebagai konteks proyek. Mulai dari `00-MASTER-INSTRUCTIONS.md`, lalu ikuti urutan dokumen berdasarkan nomor.

Dokumen ini adalah spesifikasi implementasi, bukan source code aplikasi yang sudah jadi. Coding agent harus membangun, menguji, dan memperbarui dokumentasi berdasarkan hasil nyata.

## Peta dokumen

| File | Isi |
|---|---|
| `00-MASTER-INSTRUCTIONS.md` | Instruksi utama untuk coding agent |
| `01-PRODUCT-SCOPE.md` | Visi, tujuan, fitur, batasan produk |
| `02-TECH-STACK.md` | Stack teknologi dan alasan pemilihan |
| `03-ARCHITECTURE.md` | Arsitektur sistem dan batas modul |
| `04-PROJECT-STRUCTURE.md` | Struktur direktori dan tanggung jawab file |
| `05-AGENT-LOGIC.md` | Siklus agent, planner, executor, verifikasi |
| `06-ANDROID-INTEGRATION.md` | Overlay, Accessibility, MediaProjection, lifecycle |
| `07-UI-UX-DESIGN.md` | Halaman, design system, animasi |
| `08-PROVIDER-SYSTEM.md` | Provider, endpoint, model, routing |
| `09-SCREEN-VISION-OCR.md` | Observasi layar, OCR, ekstraksi UI |
| `10-BROWSER-AUTOMATION.md` | Browser agent dan adapter |
| `11-TRANSLATION.md` | Live translation |
| `12-DATA-MEMORY-WORKFLOWS.md` | Database, memory, workflow |
| `13-SECURITY-PRIVACY.md` | Keamanan, izin, privasi |
| `14-COMPATIBILITY-BUILD.md` | Android, ABI, build |
| `15-TESTING-QA.md` | Test plan dan quality gates |
| `16-IMPLEMENTATION-ROADMAP.md` | Tahapan pengerjaan |
| `17-ACCEPTANCE-CRITERIA.md` | Definisi selesai |

## Aturan penting

- Jangan mengklaim fitur selesai jika belum diimplementasikan dan diuji.
- Jangan mengganti fitur nyata dengan tombol atau data dummy.
- Jalankan test setelah perubahan signifikan.
- Catat batasan Android yang benar-benar ditemukan.
- Jangan melewati izin atau proteksi keamanan Android.
- Aksi biasa yang sudah diotorisasi dapat berjalan otomatis; tindakan berdampak tinggi memerlukan konfirmasi yang sesuai.
