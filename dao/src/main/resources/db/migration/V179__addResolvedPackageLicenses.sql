-- This migration adds the license information that ORT resolves for the packages of an ORT run. It is computed by the
-- evaluator, or by the reporter if no evaluator is configured, with the package configurations and license choices of
-- the run applied.
--
-- As the license columns are NULL if a package has no license at all, a separate flag tells whether the license
-- information was resolved. It is false for the packages of ORT runs stored before, and of runs without an evaluator
-- or reporter. There is no backfill.

ALTER TABLE resolved_packages
    ADD COLUMN licenses_resolved BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN concluded_license TEXT    NULL,
    ADD COLUMN declared_license  TEXT    NULL,
    ADD COLUMN detected_license  TEXT    NULL,
    ADD COLUMN effective_license TEXT    NULL;

-- The license choices that were applied to the effective license of a resolved package, in the order they were
-- applied. They are stored as applied instead of referencing the license choices of the repository configuration, so
-- that they document exactly what ORT applied in this run.
CREATE TABLE resolved_package_license_choices
(
    resolved_package_id BIGINT  NOT NULL REFERENCES resolved_packages (id) ON DELETE CASCADE,
    position            INTEGER NOT NULL,
    given               TEXT    NULL,
    choice              TEXT    NOT NULL,
    comment             TEXT    NOT NULL,
    source              TEXT    NOT NULL,

    PRIMARY KEY (resolved_package_id, position)
);
