-- V219: version scoring rules on assessments/attempts and preserve fractional BPSC penalties.
-- Existing assessments remain on the legacy policy; prior attempts stay frozen in their snapshots.
ALTER TABLE assessment
  ADD COLUMN scoring_policy_code varchar(64) NOT NULL DEFAULT 'LEGACY_FRACTIONAL',
  ADD COLUMN scoring_policy_version integer NOT NULL DEFAULT 1
    CHECK (scoring_policy_version >= 1);

ALTER TABLE student_assessment_answer
  ALTER COLUMN awarded_marks TYPE numeric(16,12),
  ALTER COLUMN penalty_marks TYPE numeric(16,12);

ALTER TABLE student_assessment_attempt
  ALTER COLUMN auto_score TYPE numeric(16,12),
  ALTER COLUMN final_score TYPE numeric(16,12),
  ALTER COLUMN max_score TYPE numeric(16,12),
  ALTER COLUMN penalty_score TYPE numeric(16,12);

-- A notification profile may produce a net score below zero. Legacy policies still apply their
-- historical zero floor in application code; the durable result column must not reject BPSC maths.
ALTER TABLE student_assessment_attempt
  DROP CONSTRAINT IF EXISTS student_assessment_attempt_final_score_check;

-- Also remove any database-renamed equivalent that still constrains final_score >= 0.
DO $migration$
DECLARE constraint_name text;
BEGIN
  FOR constraint_name IN
    SELECT conname
    FROM pg_constraint
    WHERE conrelid = 'student_assessment_attempt'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) ~* 'final_score[[:space:]]*>=[[:space:]]*'
  LOOP
    EXECUTE format('ALTER TABLE student_assessment_attempt DROP CONSTRAINT %I', constraint_name);
  END LOOP;
END $migration$;

COMMENT ON COLUMN assessment.scoring_policy_code IS
  'Named immutable scoring strategy selected for new attempts; LEGACY_FRACTIONAL preserves prior behavior.';
COMMENT ON COLUMN assessment.scoring_policy_version IS
  'Version of scoring_policy_code copied into every new attempt snapshot.';

INSERT INTO app_metadata(key,value)
VALUES ('schema','versioned-assessment-scoring-policy-and-precision-v219')
ON CONFLICT(key) DO UPDATE SET value=excluded.value;
