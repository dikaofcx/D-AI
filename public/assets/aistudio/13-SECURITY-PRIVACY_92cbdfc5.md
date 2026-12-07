# Security and Privacy

## Core principles

- Least privilege.
- Explicit permission onboarding.
- Visible agent activity.
- Minimal data collection.
- Secure credential storage.
- User control over retention and deletion.

## Required controls

- API key encryption with Android Keystore-backed key material.
- Secret redaction in logs.
- Permission status monitor.
- Emergency stop.
- Pause/resume.
- Screen capture lifecycle cleanup.
- Memory deletion.
- Configurable retention.
- Sensitive-field exclusion.
- Network error handling.

## Screen data

Jelaskan kapan screenshot atau extracted text dikirim ke provider. Kirim data minimum yang diperlukan. Sediakan mode yang tidak mengirim screenshot jika fitur memungkinkan.

## High-impact actions

Terapkan confirmation gate untuk:
- mengirim pesan;
- melakukan pembelian;
- mengubah akun atau pengaturan penting;
- mengirim informasi sensitif;
- tindakan eksternal yang sulit dibatalkan.

## Platform boundaries

Jangan bypass Android permission, secure window, CAPTCHA, authentication, anti-cheat, atau mekanisme proteksi aplikasi.
