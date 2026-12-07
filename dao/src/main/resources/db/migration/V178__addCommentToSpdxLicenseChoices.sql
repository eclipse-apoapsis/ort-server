-- License choices in ORT have a comment that explains the choice, which was not stored so far. Add it, so that it is
-- available when the license choices of a run are applied or shown. License choices stored before have no comment.
ALTER TABLE spdx_license_choices ADD COLUMN comment TEXT NOT NULL DEFAULT '';
