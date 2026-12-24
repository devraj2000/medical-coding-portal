ALTER TABLE coding_reference_code ADD COLUMN long_description TEXT;
ALTER TABLE coding_import_code ADD COLUMN long_description TEXT;
COMMENT ON COLUMN coding_reference_code.long_description IS 'Full official source description retained separately from the short display title.';
