-- This migration adds a table that stores the projects of an ORT run as they were resolved by ORT, the counterpart of
-- the resolved_packages table for projects. The rows are created by the analyzer. The license information is computed
-- by the evaluator, or by the reporter if no evaluator is configured, with the package configurations and license
-- choices of the run applied.
--
-- The identifier is redundant with the identifier of the referenced project. It is stored to ensure that there is only
-- a single resolved project per identifier and ORT run, and to look up resolved projects by identifier.
--
-- In contrast to resolved packages, there is no curated project, as projects cannot be curated, and no PURL, as
-- projects have none in ORT. Whether a project is excluded is already stored in projects_analyzer_runs.
--
-- As the license columns are NULL if a project has no license at all, a separate flag tells whether the license
-- information was resolved. ORT has no concluded licenses for projects, the column only exists to keep the license
-- columns the same as for resolved packages.
--
-- There is no backfill, so ORT runs stored before have no resolved projects.

CREATE TABLE resolved_projects
(
    id                BIGSERIAL PRIMARY KEY,
    ort_run_id        BIGINT  NOT NULL REFERENCES ort_runs (id) ON DELETE CASCADE,
    identifier_id     BIGINT  NOT NULL REFERENCES identifiers (id),
    project_id        BIGINT  NOT NULL REFERENCES projects (id),
    licenses_resolved BOOLEAN NOT NULL DEFAULT FALSE,
    concluded_license TEXT    NULL,
    declared_license  TEXT    NULL,
    detected_license  TEXT    NULL,
    effective_license TEXT    NULL,

    UNIQUE (ort_run_id, identifier_id)
);

-- Speed up the foreign key checks when deleting orphaned projects.
CREATE INDEX resolved_projects_project_id_idx ON resolved_projects (project_id);

-- The license choices that were applied to the effective license of a resolved project, in the order they were
-- applied. They are stored as applied instead of referencing the license choices of the repository configuration, so
-- that they document exactly what ORT applied in this run.
CREATE TABLE resolved_project_license_choices
(
    resolved_project_id BIGINT  NOT NULL REFERENCES resolved_projects (id) ON DELETE CASCADE,
    position            INTEGER NOT NULL,
    given               TEXT    NULL,
    choice              TEXT    NOT NULL,
    comment             TEXT    NOT NULL,
    source              TEXT    NOT NULL,

    PRIMARY KEY (resolved_project_id, position)
);
