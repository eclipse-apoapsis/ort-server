-- This migration adds tables that store the license classifications of an ORT run for the licenses of its license
-- findings. The rows are created by the evaluator, or by the reporter if the run has no evaluator job, as these are
-- the workers that read the license classifications. They are stored together with the configurations applied to the
-- findings, see V183, so the same flag at the scanner run tells whether they were stored.
--
-- Only the classifications of the single licenses that the license expressions of the findings consist of are stored,
-- before and after applying license finding curations, and only the categories that are assigned to at least one of
-- these licenses.

CREATE TABLE resolved_license_categories
(
    ort_run_id  BIGINT NOT NULL REFERENCES ort_runs (id) ON DELETE CASCADE,
    name        TEXT   NOT NULL,
    description TEXT   NOT NULL,

    PRIMARY KEY (ort_run_id, name)
);

-- The categories assigned to a single license. A license without rows is not categorized.
CREATE TABLE resolved_license_categorizations
(
    ort_run_id BIGINT NOT NULL REFERENCES ort_runs (id) ON DELETE CASCADE,
    license    TEXT   NOT NULL,
    category   TEXT   NOT NULL,

    PRIMARY KEY (ort_run_id, license, category),
    FOREIGN KEY (ort_run_id, category) REFERENCES resolved_license_categories (ort_run_id, name) ON DELETE CASCADE
);
