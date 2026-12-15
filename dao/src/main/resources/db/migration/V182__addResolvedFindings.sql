-- This migration adds tables that store which license and copyright findings ORT assigns to the packages and projects
-- of an ORT run. The rows are created by the scanner from the scan results as ORT returns them for a package or
-- project: The scan results of sub-repositories are merged into the scan result of the root repository, and findings
-- outside of the VCS path or in ignored paths are removed.
--
-- The findings are not copied, but the existing findings of the scan summaries are referenced. Scan summaries and
-- their findings are never deleted, so the foreign keys to the findings have no supporting index.
--
-- There is no backfill, so ORT runs stored before have no resolved findings. A flag at the scanner run tells whether
-- the findings were resolved, as a run can also have no findings at all.

-- The files of a package or project that have at least one finding. The path is the path as ORT reports it for the
-- package or project, which includes the path of the sub-repository if the file is part of one. The checksums are
-- taken from the file list of the provenance and are NULL if they are not available.
CREATE TABLE resolved_files
(
    id                  BIGSERIAL PRIMARY KEY,
    ort_run_id          BIGINT NOT NULL REFERENCES ort_runs (id) ON DELETE CASCADE,
    identifier_id       BIGINT NOT NULL REFERENCES identifiers (id),
    sub_repository_path TEXT   NOT NULL,
    path                TEXT   NOT NULL,
    sha1                TEXT   NULL,
    sha1git             TEXT   NULL
);

-- A package or project has a file only once. The path can be longer than an index entry allows, so the index uses its
-- hash instead, like V171__healthMetrics.sql does for the documentation of health metrics.
CREATE UNIQUE INDEX resolved_files_ort_run_id_identifier_id_path
    ON resolved_files (ort_run_id, identifier_id, sha256_text(path));

CREATE TABLE resolved_license_findings
(
    resolved_file_id   BIGINT NOT NULL REFERENCES resolved_files (id) ON DELETE CASCADE,
    license_finding_id BIGINT NOT NULL REFERENCES license_findings (id),

    PRIMARY KEY (resolved_file_id, license_finding_id)
);

CREATE TABLE resolved_copyright_findings
(
    resolved_file_id     BIGINT NOT NULL REFERENCES resolved_files (id) ON DELETE CASCADE,
    copyright_finding_id BIGINT NOT NULL REFERENCES copyright_findings (id),

    PRIMARY KEY (resolved_file_id, copyright_finding_id)
);

-- The single licenses that the license expressions of the license findings of an ORT run consist of, as decomposed by
-- ORT. An expression that is a single license has itself as its only single license. This allows to query the findings
-- by single licenses without parsing the license expressions.
CREATE TABLE resolved_license_expression_licenses
(
    ort_run_id BIGINT NOT NULL REFERENCES ort_runs (id) ON DELETE CASCADE,
    expression TEXT   NOT NULL,
    license    TEXT   NOT NULL
);

-- A single license is stored only once for an expression of an ORT run. License expressions can be longer than an
-- index entry allows, so the index uses the hashes of the expression and the license instead.
CREATE UNIQUE INDEX resolved_license_expression_licenses_all_columns
    ON resolved_license_expression_licenses (ort_run_id, sha256_text(expression), sha256_text(license));

ALTER TABLE scanner_runs
    ADD COLUMN findings_resolved BOOLEAN NOT NULL DEFAULT FALSE;
