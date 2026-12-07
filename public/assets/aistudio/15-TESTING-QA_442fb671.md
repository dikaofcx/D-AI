# Testing and Quality Assurance

## Unit tests

Rust:
- task parsing;
- planner state transitions;
- action validation;
- provider serialization;
- retry policy;
- workflow validation;
- memory operations.

Kotlin:
- navigation state;
- permission state;
- overlay state;
- configuration validation;
- bridge serialization.

## Integration tests

1. App launches.
2. Navigation works.
3. Provider config persists.
4. Provider connection test returns truthful status.
5. Overlay permission flow works.
6. Overlay can be moved and dismissed.
7. Accessibility state is detected.
8. Capture consent lifecycle is handled.
9. OCR returns structured output.
10. Agent parses instruction.
11. Planner creates valid steps.
12. Validator rejects unsupported actions.
13. Executor reports actual result.
14. Browser navigation works in supported mode.
15. Translation pipeline works.
16. Task pause/resume/cancel works.
17. History persists.
18. Secrets are absent from logs.
19. APK includes expected native libraries.

## UI QA

Inspect:
- small screens;
- large screens;
- dark/light mode;
- font scaling;
- keyboard overlap;
- orientation changes;
- empty/loading/error states;
- animation performance.

## Quality gate

A phase passes only when:
- build succeeds;
- relevant tests pass;
- known failures are documented;
- no critical regression remains.
