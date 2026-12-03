-- The projection of the packages of an ORT run, with one row for each package, with the curations applied by ORT. It
-- contains only data stored by the analyzer, so that it never becomes stale. Data of other workers can be stored in
-- separate projections that are joined by the ORT run and the identifier.
--
-- Values that are filtered or sorted are stored in their own columns. The unmapped declared licenses are filtered by,
-- so they are stored in an array. All other nested values are only shown, so they are stored as JSONB.

CREATE TABLE projected_run_packages
(
    ort_run_id                 BIGINT    NOT NULL,
    projection_type            TEXT      NOT NULL DEFAULT 'run-packages' CHECK (projection_type = 'run-packages'),
    identifier_id              BIGINT    NOT NULL,
    identifier_type            TEXT      NOT NULL,
    identifier_namespace       TEXT      NOT NULL,
    identifier_name            TEXT      NOT NULL,
    identifier_version         TEXT      NOT NULL,
    purl                       TEXT      NOT NULL,
    cpe                        TEXT      NULL,
    concluded_license          TEXT      NULL,
    processed_declared_license TEXT      NULL,
    unmapped_declared_licenses TEXT[]    NOT NULL,
    mapped_declared_licenses   JSONB     NOT NULL,
    declared_licenses          JSONB     NOT NULL,
    authors                    JSONB     NOT NULL,
    description                TEXT      NOT NULL,
    homepage_url               TEXT      NOT NULL,
    binary_artifact            JSONB     NOT NULL,
    source_artifact            JSONB     NOT NULL,
    vcs                        JSONB     NOT NULL,
    vcs_processed              JSONB     NOT NULL,
    is_metadata_only           BOOLEAN   NOT NULL,
    is_modified                BOOLEAN   NOT NULL,
    source_code_origins        JSONB     NULL,
    labels                     JSONB     NOT NULL,
    published_at               TIMESTAMP NULL,
    curations                  JSONB     NOT NULL,
    shortest_dependency_paths  JSONB     NOT NULL,
    is_direct_dependency       BOOLEAN   NOT NULL,
    excluded                   BOOLEAN   NOT NULL,

    PRIMARY KEY (ort_run_id, identifier_id),
    FOREIGN KEY (ort_run_id, projection_type) REFERENCES projection_registry ON DELETE CASCADE
)
-- Like for the projected vulnerabilities, all rows of a run are inserted or deleted at once, so the table is vacuumed
-- and analyzed after smaller changes than the default.
WITH (
    autovacuum_vacuum_scale_factor = 0.02,
    autovacuum_vacuum_insert_scale_factor = 0.02,
    autovacuum_analyze_scale_factor = 0.02
);

CREATE INDEX projected_run_packages_purl_idx ON projected_run_packages (ort_run_id, purl);
CREATE INDEX projected_run_packages_identifier_idx ON projected_run_packages
    (ort_run_id, identifier_type, identifier_namespace, identifier_name, identifier_version);
CREATE INDEX projected_run_packages_processed_declared_license_idx ON projected_run_packages
    (ort_run_id, processed_declared_license);
CREATE INDEX projected_run_packages_published_at_idx ON projected_run_packages (ort_run_id, published_at);
