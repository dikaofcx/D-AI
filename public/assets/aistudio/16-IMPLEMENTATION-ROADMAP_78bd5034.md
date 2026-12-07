# Implementation Roadmap

## Phase 1 — Foundation
Repository, Gradle, Cargo, NDK, JNI spike, CI, first debug build.

## Phase 2 — Design system
Tokens, typography, reusable components, theme, navigation shell.

## Phase 3 — Main UI
Onboarding, Home, Agent, Providers, Models, Browser, Translation, Automation, History, Settings.

## Phase 4 — Overlay
WindowManager integration, drag, expand/collapse, lifecycle.

## Phase 5 — Rust core
Typed protocol, async runtime, event model, task state.

## Phase 6 — Providers
Provider adapters, endpoint config, secrets, model config, connection testing.

## Phase 7 — Observation
Accessibility extraction, MediaProjection flow, OCR, structured observation.

## Phase 8 — Action engine
Supported UI interaction, validation, execution result, verification.

## Phase 9 — Agent loop
Planner, executor coordination, retry, recovery, pause/resume/cancel.

## Phase 10 — Browser
Internal browser adapter and supported external browser interaction.

## Phase 11 — Translation
Language detection, translation, overlay, caching.

## Phase 12 — Memory and workflows
Persistence, summaries, workflow builder and runner.

## Phase 13 — Security
Keystore, redaction, retention, permission monitoring, emergency stop.

## Phase 14 — Polish
Motion, responsive UI, accessibility, performance.

## Phase 15 — Compatibility
ABI builds, device matrix, API-level testing.

## Phase 16 — Release
Release packaging, test report, docs, installation guide.

## Execution rule

Lanjut otomatis ke fase berikutnya setelah quality gate fase saat ini lolos. Jika ada blocker, kerjakan bagian independen dan laporkan blocker secara spesifik.
