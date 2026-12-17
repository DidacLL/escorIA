CREATE TABLE IF NOT EXISTS runs (
    id TEXT PRIMARY KEY,
    operation_class TEXT NOT NULL,
    input TEXT,
    output TEXT,
    started_at TEXT,
    finished_at TEXT,
    exception TEXT,
    checkpoint_position INTEGER,
    checkpoint_values TEXT
);

CREATE TABLE IF NOT EXISTS intermediate_outputs (
    run_id TEXT NOT NULL,
    position INTEGER NOT NULL,
    value TEXT,
    PRIMARY KEY (run_id, position),
    FOREIGN KEY (run_id) REFERENCES runs(id)
);

CREATE TABLE IF NOT EXISTS routines (
    class_name TEXT PRIMARY KEY,
    family TEXT,
    input_type TEXT,
    output_type TEXT,
    resumable INTEGER NOT NULL,
    body TEXT NOT NULL
);
