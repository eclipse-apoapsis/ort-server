-- This migration adds a table that stores the packages of an ORT run as they were resolved by ORT, i.e. with the
-- curations applied. This allows to use the result computed by ORT instead of applying the curations again.
--
-- The identifier is redundant with the identifier of the referenced packages, as curations cannot change it. It is
-- stored to ensure that there is only a single resolved package per identifier and ORT run, and to look up resolved
-- packages by identifier.
--
-- The curated package can be the same as the package as analyzed if no curation changed it. Packages referenced only
-- as curated packages are not linked to an analyzer run, so the orphan removal must take this table into account. To
-- prevent silently losing data if it does not, the foreign keys to the packages are not cascaded.

CREATE TABLE resolved_packages (
    id BIGSERIAL PRIMARY KEY,
    ort_run_id BIGINT NOT NULL REFERENCES ort_runs(id) ON DELETE CASCADE,
    identifier_id BIGINT NOT NULL REFERENCES identifiers(id),
    package_id BIGINT NOT NULL REFERENCES packages(id),
    curated_package_id BIGINT NOT NULL REFERENCES packages(id),
    UNIQUE(ort_run_id, identifier_id)
);

-- Speed up the foreign key checks when deleting orphaned packages, and the orphan removal itself.
CREATE INDEX resolved_packages_package_id_idx ON resolved_packages(package_id);
CREATE INDEX resolved_packages_curated_package_id_idx ON resolved_packages(curated_package_id);
