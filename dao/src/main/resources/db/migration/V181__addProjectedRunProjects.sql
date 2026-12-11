-- The projection of the projects of an ORT run, with one row for each project. Like the projection of the packages, it
-- contains only data stored by the analyzer, so that it never becomes stale. It has the same key as the resolved
-- projects, so that the data stored for them by other workers can be joined by the ORT run and the identifier.
--
-- Values that are filtered or sorted are stored in their own columns. The unmapped declared licenses are filtered by,
-- so they are stored in an array. All other nested values are only shown, so they are stored as JSONB.

CREATE TABLE projected_run_projects
(
    ort_run_id                 BIGINT  NOT NULL,
    projection_type            TEXT    NOT NULL DEFAULT 'run-projects' CHECK (projection_type = 'run-projects'),
    identifier_id              BIGINT  NOT NULL,
    identifier_type            TEXT    NOT NULL,
    identifier_namespace       TEXT    NOT NULL,
    identifier_name            TEXT    NOT NULL,
    identifier_version         TEXT    NOT NULL,
    cpe                        TEXT    NULL,
    definition_file_path       TEXT    NOT NULL,
    processed_declared_license TEXT    NULL,
    unmapped_declared_licenses TEXT[]  NOT NULL,
    mapped_declared_licenses   JSONB   NOT NULL,
    declared_licenses          JSONB   NOT NULL,
    authors                    JSONB   NOT NULL,
    vcs                        JSONB   NOT NULL,
    vcs_processed              JSONB   NOT NULL,
    description                TEXT    NOT NULL,
    homepage_url               TEXT    NOT NULL,
    scope_names                JSONB   NOT NULL,
    excluded                   BOOLEAN NOT NULL,

    PRIMARY KEY (ort_run_id, identifier_id),
    FOREIGN KEY (ort_run_id, projection_type) REFERENCES projection_registry ON DELETE CASCADE
)
-- Like for the other projections, all rows of a run are inserted or deleted at once, so the table is vacuumed and
-- analyzed after smaller changes than the default.
WITH (
    autovacuum_vacuum_scale_factor = 0.02,
    autovacuum_vacuum_insert_scale_factor = 0.02,
    autovacuum_analyze_scale_factor = 0.02
);
