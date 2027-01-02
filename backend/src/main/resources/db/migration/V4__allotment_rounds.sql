ALTER TABLE admissions.application
    ADD COLUMN asat_score smallint CHECK (asat_score IS NULL OR asat_score BETWEEN 0 AND 240);

ALTER TABLE admissions.staff_role
    ADD COLUMN can_approve boolean NOT NULL DEFAULT false;

INSERT INTO admissions.staff_role (institution, code, can_review, can_approve)
SELECT id, 'APPROVER', true, true FROM admissions.institution
ON CONFLICT DO NOTHING;

CREATE TABLE admissions.allotment_round (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    institution varchar(60) NOT NULL REFERENCES admissions.institution(id),
    course varchar(40) NOT NULL,
    centre varchar(80) NOT NULL CHECK (btrim(centre) <> ''),
    star_capacity int NOT NULL DEFAULT 60 CHECK (star_capacity > 0),
    regular_capacity int NOT NULL DEFAULT 120 CHECK (regular_capacity > 0),
    status text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'APPROVED')),
    approved_by varchar(80),
    approved_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (institution, course) REFERENCES admissions.course (institution, name),
    CHECK (status <> 'APPROVED' OR (approved_by IS NOT NULL AND approved_at IS NOT NULL))
);

CREATE TABLE admissions.allotment (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    round_id uuid NOT NULL REFERENCES admissions.allotment_round(id),
    application_id uuid NOT NULL REFERENCES admissions.application(id),
    merit_rank int NOT NULL CHECK (merit_rank > 0),
    asat_score smallint,
    batch_name varchar(40) NOT NULL,
    accepted_at timestamptz,
    UNIQUE (round_id, application_id),
    UNIQUE (round_id, merit_rank)
);

CREATE INDEX allotment_round_rank ON admissions.allotment(round_id, merit_rank);
CREATE INDEX allotment_application ON admissions.allotment(application_id);
