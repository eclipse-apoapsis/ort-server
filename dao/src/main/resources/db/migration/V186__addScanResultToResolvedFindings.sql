-- This migration adds the scan result to the license and copyright findings that ORT assigns to the files of packages
-- and projects. The scan result tells which scanner created a finding and which provenance was scanned. It cannot
-- always be derived from the finding, because scan results with equal content share a scan summary and thereby also
-- its findings.
--
-- For the existing rows, the scan result is taken from the scan results of the ORT run that have the scan summary of
-- the finding. If there are multiple, the one with the highest ID is used, as it is the newest one.
--
-- Scan results are never deleted, so the foreign keys to them have no supporting index.

ALTER TABLE resolved_license_findings
    ADD COLUMN scan_result_id BIGINT NULL REFERENCES scan_results (id);

UPDATE resolved_license_findings rlf
SET scan_result_id = (SELECT max(sr.id)
                      FROM resolved_files rf
                               JOIN scanner_jobs sj ON sj.ort_run_id = rf.ort_run_id
                               JOIN scanner_runs srun ON srun.scanner_job_id = sj.id
                               JOIN scanner_runs_scan_results srsr ON srsr.scanner_run_id = srun.id
                               JOIN scan_results sr ON sr.id = srsr.scan_result_id
                               JOIN license_findings lf ON lf.scan_summary_id = sr.scan_summary_id
                      WHERE rf.id = rlf.resolved_file_id
                        AND lf.id = rlf.license_finding_id);

ALTER TABLE resolved_license_findings
    ALTER COLUMN scan_result_id SET NOT NULL;

ALTER TABLE resolved_copyright_findings
    ADD COLUMN scan_result_id BIGINT NULL REFERENCES scan_results (id);

UPDATE resolved_copyright_findings rcf
SET scan_result_id = (SELECT max(sr.id)
                      FROM resolved_files rf
                               JOIN scanner_jobs sj ON sj.ort_run_id = rf.ort_run_id
                               JOIN scanner_runs srun ON srun.scanner_job_id = sj.id
                               JOIN scanner_runs_scan_results srsr ON srsr.scanner_run_id = srun.id
                               JOIN scan_results sr ON sr.id = srsr.scan_result_id
                               JOIN copyright_findings cf ON cf.scan_summary_id = sr.scan_summary_id
                      WHERE rf.id = rcf.resolved_file_id
                        AND cf.id = rcf.copyright_finding_id);

ALTER TABLE resolved_copyright_findings
    ALTER COLUMN scan_result_id SET NOT NULL;
