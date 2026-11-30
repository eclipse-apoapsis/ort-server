-- Package curations can set the concluded license of a package. Store it, so that packages with curations applied can
-- be stored completely.

ALTER TABLE packages ADD COLUMN concluded_license text;
