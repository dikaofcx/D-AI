# Data, Memory, and Workflows

## Local persistence

Gunakan Room/SQLite untuk:
- provider metadata;
- model metadata;
- task history;
- workflow definitions;
- user preferences;
- memory entries;
- execution events.

Secret tidak boleh disimpan sebagai plaintext dalam database biasa.

## Memory

Jenis:
- task-scoped context;
- user-approved preferences;
- task summaries;
- workflow references.

Sediakan:
- list/search;
- inspect;
- delete;
- retention controls.

Jangan menyimpan screenshot atau teks sensitif secara default.

## Workflow

Workflow memiliki:
- workflow ID;
- name;
- description;
- input schema;
- ordered steps;
- expected outcomes;
- permission requirements;
- version;
- timestamps.

Validasi workflow sebelum eksekusi. Jangan menjalankan workflow yang meminta permission yang tidak tersedia.

## History

Catat status task, durasi, provider, action summary, dan error code. Redact secret dan data sensitif.
