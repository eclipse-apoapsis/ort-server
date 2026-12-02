-- The overall rating of a vulnerability as computed with ORT's logic by the advisor worker. It is stored per advisor
-- result, because vulnerabilities and their references are deduplicated across runs, while the rating can depend on
-- the ORT version used for the run. The rating is stored as the name of the VulnerabilityRating enum entry. It is NULL
-- for advisor runs stored before the rating was stored.
ALTER TABLE advisor_results_vulnerabilities ADD COLUMN rating TEXT NULL;
