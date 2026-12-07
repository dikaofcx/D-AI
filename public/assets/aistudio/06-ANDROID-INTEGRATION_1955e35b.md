# Android Integration

## Floating overlay

Gunakan WindowManager dengan tipe window yang sesuai versi Android. Tangani:
- permission overlay;
- drag;
- edge snap;
- expand/collapse;
- posisi tersimpan;
- safe area;
- lifecycle dan process recreation;
- touch passthrough hanya jika perilakunya sah dan jelas bagi pengguna.

## AccessibilityService

Gunakan untuk:
- membaca node UI yang tersedia;
- menemukan teks dan content description;
- memahami struktur interaksi;
- melakukan aksi yang diizinkan melalui API accessibility.

Batas:
- tidak semua aplikasi mengekspos struktur UI;
- secure/protected views dapat membatasi observasi;
- jangan menganggap koordinat atau node selalu stabil;
- jangan menggunakan service untuk mengakali proteksi aplikasi.

## MediaProjection

- Mulai capture hanya setelah persetujuan sistem.
- Tangani callback penghentian projection.
- Hentikan capture saat task selesai atau permission dicabut.
- Jangan menyimpan screenshot lebih lama dari yang dibutuhkan.
- Hormati secure content yang tidak dapat dicapture.

## Background execution

Patuhi foreground service type, notification, background restrictions, dan lifecycle sesuai Android version. Jangan menjanjikan agent berjalan tanpa batas jika OS menghentikannya.

## Permission onboarding

Jelaskan alasan setiap permission dan sediakan tombol menuju pengaturan Android yang relevan. Deteksi status izin ketika aplikasi kembali aktif.
