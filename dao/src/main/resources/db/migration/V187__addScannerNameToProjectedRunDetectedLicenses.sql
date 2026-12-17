-- This migration adds the name of the scanner to the projection of the detected licenses of an ORT run, so that the
-- detected licenses can be filtered by scanner. The version and the configuration of the scanner are not part of the
-- projection, as they are not used to filter.
--
-- The projection now has one row for each combination of a package or project, a license expression, a status, and a
-- scanner. The existing rows get an empty scanner name. They are not used anymore, because the schema version of the
-- projection is increased, so that the projection of a run is built again when it is requested the next time.

ALTER TABLE projected_run_detected_licenses
    ADD COLUMN scanner_name TEXT NOT NULL DEFAULT '';

DROP INDEX projected_run_detected_licenses_key;

CREATE UNIQUE INDEX projected_run_detected_licenses_key
    ON projected_run_detected_licenses
        (ort_run_id, projection_type, identifier_id, sha256_text(expression), status, scanner_name);
