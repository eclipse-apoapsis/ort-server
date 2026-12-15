-- This migration adds tables that store how ORT applies the configuration of an ORT run to the findings that it
-- assigns to the packages and projects, see the tables added in V182. The rows are created by the evaluator, or by the
-- reporter if the run has no evaluator job, as these are the workers that know the package configurations and license
-- choices of the run.
--
-- The tables are sparse: Only findings and files the configuration applies to have rows. A flag at the scanner run
-- therefore tells whether the data was stored, as there is no backfill, and as the configuration of a run can also
-- apply to none of its findings.

-- The license finding curation that ORT applied to a license finding of a file. The concluded license of the curation
-- is the curated license of the finding, and the finding is removed if it is NONE. ORT applies at most one curation to
-- a finding.
CREATE TABLE resolved_license_finding_curations
(
    resolved_file_id            BIGINT NOT NULL,
    license_finding_id          BIGINT NOT NULL,
    license_finding_curation_id BIGINT NOT NULL REFERENCES license_finding_curations (id),

    PRIMARY KEY (resolved_file_id, license_finding_id),
    FOREIGN KEY (resolved_file_id, license_finding_id)
        REFERENCES resolved_license_findings (resolved_file_id, license_finding_id) ON DELETE CASCADE
);

-- The path excludes that match a file, which mark all findings of the file as excluded.
CREATE TABLE resolved_file_path_excludes
(
    resolved_file_id BIGINT NOT NULL REFERENCES resolved_files (id) ON DELETE CASCADE,
    path_exclude_id  BIGINT NOT NULL REFERENCES path_excludes (id),

    PRIMARY KEY (resolved_file_id, path_exclude_id)
);

-- The license findings that ORT matched a copyright finding to. A copyright finding can be matched to license findings
-- of another file, as ORT matches otherwise unmatched copyright findings to the findings of root license files.
CREATE TABLE resolved_copyright_finding_matches
(
    resolved_file_id         BIGINT NOT NULL,
    copyright_finding_id     BIGINT NOT NULL,
    license_resolved_file_id BIGINT NOT NULL,
    license_finding_id       BIGINT NOT NULL,

    PRIMARY KEY (resolved_file_id, copyright_finding_id, license_resolved_file_id, license_finding_id),
    FOREIGN KEY (resolved_file_id, copyright_finding_id)
        REFERENCES resolved_copyright_findings (resolved_file_id, copyright_finding_id) ON DELETE CASCADE,
    FOREIGN KEY (license_resolved_file_id, license_finding_id)
        REFERENCES resolved_license_findings (resolved_file_id, license_finding_id) ON DELETE CASCADE
);

-- The primary key does not cover the lookup by license finding, which is required when license findings are deleted.
CREATE INDEX resolved_copyright_finding_matches_license_finding
    ON resolved_copyright_finding_matches (license_resolved_file_id, license_finding_id);

-- Whether the statement of a copyright finding is copyright garbage according to the configuration of the run.
ALTER TABLE resolved_copyright_findings
    ADD COLUMN garbage BOOLEAN NOT NULL DEFAULT FALSE;

-- The single licenses of a package or project that are not part of its effective license because of a license choice,
-- with the license choice that removed them.
CREATE TABLE resolved_not_chosen_licenses
(
    ort_run_id    BIGINT NOT NULL REFERENCES ort_runs (id) ON DELETE CASCADE,
    identifier_id BIGINT NOT NULL REFERENCES identifiers (id),
    license       TEXT   NOT NULL,
    given         TEXT   NULL,
    choice        TEXT   NOT NULL,

    PRIMARY KEY (ort_run_id, identifier_id, license)
);

ALTER TABLE scanner_runs
    ADD COLUMN findings_configured BOOLEAN NOT NULL DEFAULT FALSE;
