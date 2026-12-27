-- Core application schema initialized by Database.open() via Jdbi.
-- UUIDs, ISO-8601 Instants and JSON payloads are stored as TEXT.

-- Flat Run history; finished_at IS NULL AND checkpoint IS NOT NULL identifies startup recovery candidates.
CREATE TABLE IF NOT EXISTS runs (
    id TEXT PRIMARY KEY,
    caller_id TEXT,
    operation_class TEXT NOT NULL,
    input TEXT,
    output TEXT,
    started_at TEXT,
    finished_at TEXT,
    exception TEXT,
    checkpoint TEXT
);

-- Intermediate outputs published via Consumer<O>, ordered by zero-based position per Run.
CREATE TABLE IF NOT EXISTS intermediate_outputs (
    run_id TEXT NOT NULL,
    position INTEGER NOT NULL,
    value TEXT,
    PRIMARY KEY (run_id, position),
    FOREIGN KEY (run_id) REFERENCES runs(id)
);

-- Owner-authored Routine sources saved independently of compilation success.
CREATE TABLE IF NOT EXISTS routines (
    class_name TEXT PRIMARY KEY,
    title TEXT NOT NULL DEFAULT '',
    description TEXT NOT NULL DEFAULT '',
    family TEXT,
    input_type TEXT,
    output_type TEXT,
    resumable INTEGER NOT NULL,
    imports TEXT NOT NULL DEFAULT '[]',
    shared_operations TEXT NOT NULL DEFAULT '[]',
    body TEXT NOT NULL
);

-- Instantiated Triggers binding events or OS conditions to Operation/Routine classes.
CREATE TABLE IF NOT EXISTS triggers (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    trigger_class TEXT NOT NULL,
    config_json TEXT,
    operation_class TEXT NOT NULL,
    input_json TEXT,
    enabled INTEGER NOT NULL
);

-- Named events declared by Core, Companion, Dashboard, or external callers.
CREATE TABLE IF NOT EXISTS declared_events (
    name TEXT PRIMARY KEY,
    description TEXT NOT NULL DEFAULT ''
);
