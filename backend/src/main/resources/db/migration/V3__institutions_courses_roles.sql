CREATE TABLE admissions.institution (
    id varchar(60) PRIMARY KEY CHECK (btrim(id) <> ''),
    name text NOT NULL CHECK (btrim(name) <> '')
);

CREATE TABLE admissions.course (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    institution varchar(60) NOT NULL REFERENCES admissions.institution(id),
    name varchar(40) NOT NULL CHECK (btrim(name) <> ''),
    UNIQUE (institution, name)
);

CREATE TABLE admissions.staff_role (
    institution varchar(60) NOT NULL REFERENCES admissions.institution(id),
    code varchar(40) NOT NULL,
    can_review boolean NOT NULL DEFAULT false,
    PRIMARY KEY (institution, code)
);

INSERT INTO admissions.institution VALUES ('ascent', 'Ascent Academy');
-- Preserve any additional institutions already represented in V2.
INSERT INTO admissions.institution (id, name)
SELECT institution, institution FROM admissions.application
UNION SELECT institution, institution FROM admissions.reviewer
ON CONFLICT DO NOTHING;

INSERT INTO admissions.course (institution, name) VALUES
    ('ascent','JEE 2-Yr (XI)'), ('ascent','JEE 1-Yr (XII)'), ('ascent','JEE Repeater'),
    ('ascent','NEET 2-Yr (XI)'), ('ascent','NEET 1-Yr (XII)'), ('ascent','NEET Repeater');
INSERT INTO admissions.course (institution, name)
SELECT DISTINCT institution, course FROM admissions.application
ON CONFLICT DO NOTHING;

INSERT INTO admissions.staff_role (institution, code, can_review)
SELECT id, 'REVIEWER', true FROM admissions.institution;

ALTER TABLE admissions.application
    ADD CONSTRAINT application_course_fk FOREIGN KEY (institution, course)
    REFERENCES admissions.course (institution, name);

ALTER TABLE admissions.reviewer
    ADD COLUMN role_code varchar(40) NOT NULL DEFAULT 'REVIEWER',
    ADD CONSTRAINT reviewer_role_fk FOREIGN KEY (institution, role_code)
    REFERENCES admissions.staff_role (institution, code);
