CREATE TABLE runs (
    id              TEXT PRIMARY KEY,
    operation_class TEXT NOT NULL,
    input           TEXT,
    output          TEXT,
    started_at      TEXT NOT NULL,
    finished_at     TEXT,
    exception       TEXT,
    checkpoint      INTEGER,
    checkpoint_data TEXT
);

CREATE TABLE intermediate_outputs (
    run_id       TEXT NOT NULL REFERENCES runs(id),
    output_index INTEGER NOT NULL,
    output       TEXT,
    PRIMARY KEY (run_id, output_index)
);
