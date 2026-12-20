-- The licence details a clinician's invitation carries (PRD F2 step 2, D-052). Accepting copies them to
-- practitioner_profile, whose own checks they repeat.
ALTER TABLE invitation
    ADD COLUMN cadre          TEXT,
    ADD COLUMN licence_body   TEXT,
    ADD COLUMN licence_number TEXT CHECK (btrim(licence_number) <> ''),
    ADD COLUMN specialty      TEXT CHECK (btrim(specialty) <> ''),
    ADD CONSTRAINT ck_invitation_practitioner CHECK (
        (cadre IS NULL AND licence_body IS NULL AND licence_number IS NULL AND specialty IS NULL)
            OR (cadre IS NOT NULL AND licence_body IS NOT NULL AND licence_number IS NOT NULL AND (
                (cadre = 'doctor' AND licence_body = 'MDCN')
                    OR (cadre IN ('nurse', 'midwife') AND licence_body = 'NMCN')
                    OR (cadre IN ('pharmacist', 'pharmacy_technician') AND licence_body = 'PCN')
                    OR (cadre IN ('medical_laboratory_scientist', 'medical_laboratory_technician') AND licence_body = 'MLSCN'))));
