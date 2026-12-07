# System Architecture

## Gambaran lapisan

```text
Android UI (Compose)
       |
Android App Services
       |
Typed Kotlin <-> Rust Bridge
       |
Rust Agent Core
       |
Provider / Tool / Storage Adapters
```

## Android application layer

Menangani:
- lifecycle aplikasi dan service;
- UI dan navigation;
- overlay;
- permission flows;
- screen capture;
- accessibility integration;
- notification dan foreground execution;
- browser host;
- local secure storage.

## Rust core

Menangani:
- agent orchestration;
- intent/task representation;
- planning;
- tool selection;
- action validation;
- execution coordination;
- provider routing;
- memory retrieval;
- workflow engine;
- retry dan recovery;
- event log.

## Batas tanggung jawab

Rust tidak boleh memanggil Android framework secara langsung tanpa bridge. Kotlin tidak boleh mengimplementasikan ulang planner Rust.

## Bridge contract

Definisikan message envelope dengan:
- `request_id`
- `task_id`
- `message_type`
- `payload`
- `created_at`
- `schema_version`

Gunakan typed request/response dan error codes. Jangan mengirim object UI Android mentah ke Rust.

## Event model

Event minimal:
- `AgentStarted`
- `ObservationReady`
- `PlanUpdated`
- `ActionStarted`
- `ActionFinished`
- `ActionFailed`
- `TaskPaused`
- `TaskResumed`
- `TaskCancelled`
- `TaskCompleted`
- `AgentError`

## Failure boundaries

- Provider gagal: retry terbatas atau fallback sesuai konfigurasi.
- Bridge gagal: hentikan task dengan status recoverable.
- Permission dicabut: hentikan operasi yang bergantung pada permission.
- Screen berubah: lakukan observation ulang sebelum action lanjutan.
