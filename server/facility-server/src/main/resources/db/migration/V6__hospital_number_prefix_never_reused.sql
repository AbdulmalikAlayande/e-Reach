-- A hospital number starts with its facility's prefix and is never reused, so a soft-deleted facility keeps its
-- prefix for good (D-047). The national code index stays partial (D-018).
-- If two facilities already share a prefix, this fails: one of them must be given a new prefix by hand first.
DROP INDEX ux_facility_prefix;
CREATE UNIQUE INDEX ux_facility_prefix ON facility (hospital_number_prefix);
