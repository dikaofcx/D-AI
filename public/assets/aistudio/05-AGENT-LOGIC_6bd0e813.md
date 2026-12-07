# Agent Logic

## Execution loop

```text
User instruction
      |
Parse intent
      |
Create task state
      |
Observe current context
      |
Build structured observation
      |
Planner proposes next step
      |
Validate action and permissions
      |
Execute permitted action
      |
Observe again
      |
Verify expected result
   /       \
success   failure
  |          |
next step   recover / stop
  |
complete
```

## Task state

Task state minimal:
- task ID;
- original instruction;
- current objective;
- plan steps;
- current step;
- observation reference;
- execution status;
- retry count;
- cancellation token;
- timestamps.

## Planner

Planner:
- mengubah instruksi menjadi objective;
- membuat langkah terukur;
- memilih tool yang tersedia;
- menentukan expected outcome;
- memperbarui rencana berdasarkan observation baru.

Planner tidak boleh mengarang bahwa suatu action berhasil.

## Action validation

Sebelum eksekusi, validasi:
- tool tersedia;
- permission tersedia;
- target masih relevan;
- parameter valid;
- action sesuai objective;
- risiko action;
- apakah konfirmasi tambahan diperlukan.

## Executor

Executor menjalankan satu action pada satu waktu dan mengembalikan hasil terstruktur.

## Verification

Setelah action:
- lakukan observation baru bila diperlukan;
- bandingkan kondisi aktual dengan expected outcome;
- tandai success hanya jika ada bukti;
- jika hasil tidak pasti, jangan mengulang action berisiko secara otomatis.

## Recovery

Gunakan retry terbatas untuk error sementara. Jika konteks berubah atau hasil ambigu, observe ulang. Jika permission hilang, pause dan tampilkan instruksi izin yang diperlukan.

## Controls

Harus tersedia:
- pause;
- resume;
- cancel;
- emergency stop.

Task biasa yang sudah diotorisasi berjalan otomatis. Konfirmasi digunakan untuk tindakan berdampak tinggi atau yang diwajibkan platform.
