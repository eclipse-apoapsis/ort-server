-- Rule violations without license sources have been stored either as an empty string or, since the fix for
-- https://github.com/eclipse-apoapsis/ort-server/issues/4229, as NULL. As there is no semantic difference between the
-- two, consistently store them as an empty string and prevent NULL values.

UPDATE rule_violations SET license_sources = '' WHERE license_sources IS NULL;

ALTER TABLE rule_violations ALTER COLUMN license_sources SET NOT NULL;
