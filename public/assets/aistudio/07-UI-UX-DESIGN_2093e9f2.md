# UI/UX Design Specification

## Brand

**D.A.I — Dika Artificial Intelligence**

## Art direction

Premium productivity software dengan inspirasi visual Apple:
- layout bersih;
- typography hierarchy kuat;
- spacing konsisten;
- warna aksen terbatas;
- dark dan light theme;
- surface subtle;
- blur hanya jika performa memadai;
- ikon konsisten;
- tidak memakai template dashboard AI generik.

## Navigation

Halaman:
1. Home
2. Agent workspace
3. Providers
4. Models
5. Browser
6. Screen Vision
7. Translation
8. Automation
9. Workflows
10. Memory
11. History
12. Settings

## Home

Tampilkan status agent, active task, model aktif, quick actions, recent tasks, dan command input.

## Agent workspace

Tampilkan objective, plan, current step, progress, observation state, action timeline, pause/resume/stop.

## Provider screens

Form provider harus memvalidasi URL, field wajib, dan format konfigurasi. API key harus masked dan tidak pernah ditampilkan dalam log.

## Floating panel

Mode compact dan expanded. Sediakan command input, status agent, shortcuts, dan kontrol stop.

## States

Setiap screen harus memiliki:
- loading;
- empty;
- error;
- success;
- disabled;
- permission-required state.

## Reusable components

- DAIButton
- DAICard
- DAITextField
- DAIStatusIndicator
- DAIProgressIndicator
- DAIProviderCard
- DAITaskCard
- DAIModal
- DAIBottomSheet
- DAIFloatingPanel

## Motion

Animasi untuk splash, overlay, navigation, cards, loading, thinking, translation reveal, task progress, success, dan error.

Hormati reduced-motion preference. Jangan menjalankan animasi mahal terus-menerus di background.
