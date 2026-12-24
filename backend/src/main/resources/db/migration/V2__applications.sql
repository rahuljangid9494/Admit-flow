CREATE TABLE admissions.application (
    id uuid PRIMARY KEY,
    institution varchar(60) NOT NULL,
    access_hash bytea NOT NULL,
    student_name varchar(120) NOT NULL,
    dob date NOT NULL,
    parent_mobile varchar(10) NOT NULL,
    course varchar(40) NOT NULL,
    centre varchar(80) NOT NULL,
    source varchar(80) NOT NULL,
    fee_plan varchar(30) NOT NULL,
    submitted_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX application_queue ON admissions.application(institution, submitted_at DESC);

CREATE TABLE admissions.document (
    id uuid PRIMARY KEY,
    application_id uuid NOT NULL REFERENCES admissions.application(id),
    filename varchar(180) NOT NULL,
    media_type text NOT NULL,
    content bytea NOT NULL CHECK (octet_length(content) BETWEEN 1 AND 5242880),
    status text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','VERIFIED','REJECTED')),
    reason varchar(500),
    reviewed_at timestamptz,
    CHECK (status <> 'REJECTED' OR nullif(trim(reason), '') IS NOT NULL)
);

CREATE INDEX application_files ON admissions.document(application_id);

CREATE TABLE admissions.reviewer (
    username varchar(80) PRIMARY KEY,
    institution varchar(60) NOT NULL,
    password_hash text NOT NULL
);
