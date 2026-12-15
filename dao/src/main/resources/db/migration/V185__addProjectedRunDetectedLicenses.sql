-- The projection of the detected licenses of an ORT run. It aggregates the license findings that ORT assigns to the
-- packages and projects of the run, see V182, with one row for each combination of a package or project, the license
-- expression of the findings, and their status.
--
-- There are two types of this projection, so that neither becomes stale: The first one only contains data stored by
-- the scanner. The second one also contains how ORT applied the configuration of the run to the findings, see V183,
-- and is used once this data was stored by the evaluator or the reporter. As both can exist for a run, the type is
-- part of the key.
--
-- The expression is the license of the finding after a license finding curation was applied. For findings that were
-- removed by a curation it is the detected license. The single licenses of the expression are stored in an array, so
-- that the findings can be filtered by license without parsing the expression.
CREATE TABLE projected_run_detected_licenses
(
    ort_run_id           BIGINT  NOT NULL,
    projection_type      TEXT    NOT NULL CHECK (projection_type IN
                                                 ('run-detected-licenses-resolved',
                                                  'run-detected-licenses-configured')),
    identifier_id        BIGINT  NOT NULL,
    identifier_type      TEXT    NOT NULL,
    identifier_namespace TEXT    NOT NULL,
    identifier_name      TEXT    NOT NULL,
    identifier_version   TEXT    NOT NULL,

    -- The package URL of a package, so that packages can be shown and sorted by it. It is NULL for projects.
    purl                 TEXT,

    is_project           BOOLEAN NOT NULL,
    excluded             BOOLEAN NOT NULL,
    expression           TEXT    NOT NULL,
    status               TEXT    NOT NULL,
    finding_count        BIGINT  NOT NULL,
    licenses             TEXT[]  NOT NULL,

    -- The licenses of the expression that are not part of the effective license of the package or project because of
    -- a license choice. It is empty for findings that are excluded or removed, as ORT applies license choices last.
    not_chosen_licenses  TEXT[]  NOT NULL,

    FOREIGN KEY (ort_run_id, projection_type) REFERENCES projection_registry ON DELETE CASCADE
)
-- Like for the other projections, all rows of a run are inserted or deleted at once, so the table is vacuumed and
-- analyzed after smaller changes than the default.
WITH (
    autovacuum_vacuum_scale_factor = 0.02,
    autovacuum_vacuum_insert_scale_factor = 0.02,
    autovacuum_analyze_scale_factor = 0.02
);

-- The key of the projection. License expressions can be longer than an index entry allows, so the index uses the hash
-- of the expression instead, like the index on the single licenses of the expressions in V182 does.
CREATE UNIQUE INDEX projected_run_detected_licenses_key
    ON projected_run_detected_licenses (ort_run_id, projection_type, identifier_id, sha256_text(expression), status);
