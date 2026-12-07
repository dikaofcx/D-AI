# Compatibility and Build

## Android target range

Target dukungan: Android 10 sampai Android 17.

Gunakan minSdk yang sesuai Android 10 dan target/compile SDK yang sesuai toolchain stabil saat implementasi.

Jangan mengunci asumsi API level tanpa memeriksa SDK yang tersedia pada build environment.

## Native ABIs

Wajib diupayakan:
- `armeabi-v7a`
- `arm64-v8a`

Opsional:
- `x86`
- `x86_64`

ABI Android standar tidak menyediakan dukungan umum untuk ARMv5/ARMv6.

## Build outputs

- Debug APK untuk development.
- Release APK.
- APK per ABI jika diperlukan.
- Universal APK hanya jika seluruh native dependencies mendukung packaging tersebut.

## Build checks

- Gradle build.
- Cargo check/test.
- JNI symbol/load verification.
- APK contents inspection.
- ABI verification.
- Dependency/license audit.

## Compatibility matrix

Catat untuk setiap perangkat/OS:
- device;
- Android version/API;
- ABI;
- install result;
- launch result;
- overlay result;
- accessibility result;
- capture result;
- agent task result;
- known limitations.

Jangan mengklaim Android 10–17 telah teruji hanya karena project berhasil compile.
