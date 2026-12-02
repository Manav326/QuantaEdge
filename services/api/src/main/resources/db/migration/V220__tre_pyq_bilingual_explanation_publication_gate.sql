-- V220: TRE PYQ questions marked as bilingual cannot be approved with a one-language explanation.
-- Keep this requirement scoped to the TRE 1.0/2.0/3.0 source papers; legacy assessment
-- review contracts remain unchanged. This is a forward-only replacement of the V204 gate.

CREATE OR REPLACE FUNCTION assessment_question_snapshot_publish_ready(p_snapshot jsonb)
RETURNS boolean
LANGUAGE sql
IMMUTABLE
PARALLEL SAFE
AS $qe_assessment_snapshot_ready$
  SELECT COALESCE(CASE
    WHEN p_snapshot IS NULL OR jsonb_typeof(p_snapshot) IS DISTINCT FROM 'object' THEN false
    WHEN coalesce(p_snapshot->>'question_review_status','PENDING_HUMAN_REVIEW') <> 'APPROVED' THEN false
    WHEN coalesce(
      p_snapshot->>'answer_review_status',
      p_snapshot->>'question_review_status',
      'PENDING_HUMAN_REVIEW'
    ) <> 'APPROVED' THEN false
    WHEN nullif(btrim(p_snapshot->>'explanation'),'') IS NULL THEN false
    WHEN p_snapshot->>'source_exam_cycle' IN ('TRE 1.0','TRE 2.0','TRE 3.0')
      AND coalesce(p_snapshot->>'content_language_policy','')='BILINGUAL_SOURCE_VARIANTS'
      AND (
        nullif(btrim(p_snapshot->'explanation_i18n'->>'en'),'') IS NULL
        OR nullif(btrim(p_snapshot->'explanation_i18n'->>'hi'),'') IS NULL
      ) THEN false
    WHEN jsonb_typeof(p_snapshot->'answer_payload') IS DISTINCT FROM 'object' THEN false
    ELSE CASE coalesce(p_snapshot->'answer_payload'->>'kind','')
      WHEN 'OPTION' THEN
        jsonb_typeof(p_snapshot->'answer_payload'->'value') IN ('string','number')
        AND nullif(btrim(p_snapshot->'answer_payload'->>'value'),'') IS NOT NULL
        AND EXISTS (
          SELECT 1
          FROM jsonb_array_elements(
            CASE WHEN jsonb_typeof(p_snapshot->'options')='array'
                 THEN p_snapshot->'options' ELSE '[]'::jsonb END
          ) option_row
          WHERE coalesce(option_row->>'key',option_row->>'option_key') =
            p_snapshot->'answer_payload'->>'value'
        )
      WHEN 'MULTI_OPTION' THEN
        CASE WHEN jsonb_typeof(p_snapshot->'answer_payload'->'value')='array' THEN
          jsonb_array_length(p_snapshot->'answer_payload'->'value') > 0
          AND NOT EXISTS (
            SELECT 1
            FROM jsonb_array_elements(p_snapshot->'answer_payload'->'value') selected_key
            WHERE jsonb_typeof(selected_key) NOT IN ('string','number')
              OR nullif(btrim(selected_key #>> '{}'),'') IS NULL
              OR NOT EXISTS (
                SELECT 1
                FROM jsonb_array_elements(
                  CASE WHEN jsonb_typeof(p_snapshot->'options')='array'
                       THEN p_snapshot->'options' ELSE '[]'::jsonb END
                ) option_row
                WHERE coalesce(option_row->>'key',option_row->>'option_key') =
                  selected_key #>> '{}'
              )
          )
        ELSE false END
      WHEN 'TEXT' THEN
        jsonb_typeof(p_snapshot->'answer_payload'->'value')='string'
        AND nullif(btrim(p_snapshot->'answer_payload'->'value' #>> '{}'),'') IS NOT NULL
      WHEN 'NUMERIC' THEN
        jsonb_typeof(p_snapshot->'answer_payload'->'value') IN ('number','string')
        AND coalesce(p_snapshot->'answer_payload'->'value' #>> '{}','')
          ~ '^[+-]?([0-9]+([.][0-9]*)?|[.][0-9]+)([eE][+-]?[0-9]+)?$'
      WHEN 'ORDER' THEN
        CASE WHEN jsonb_typeof(p_snapshot->'answer_payload'->'value')='array'
          THEN jsonb_array_length(p_snapshot->'answer_payload'->'value') > 0
          ELSE false END
      WHEN 'MATCH' THEN
        (jsonb_typeof(p_snapshot->'answer_payload'->'value')='object'
          AND p_snapshot->'answer_payload'->'value' <> '{}'::jsonb)
        OR
        (jsonb_typeof(p_snapshot->'answer_payload'->'value')='array'
          AND jsonb_array_length(p_snapshot->'answer_payload'->'value') > 0)
      ELSE false
    END
  END, false);
$qe_assessment_snapshot_ready$;

COMMENT ON FUNCTION assessment_question_snapshot_publish_ready(jsonb) IS
  'Single publication gate for assessment snapshots. Requires both review states approved, a non-empty explanation and valid typed answer. For TRE 1.0/2.0/3.0 questions explicitly marked BILINGUAL_SOURCE_VARIANTS, both English and Hindi explanation_i18n entries must also be non-empty. Supports OPTION, MULTI_OPTION, TEXT, NUMERIC, ORDER and MATCH.';

INSERT INTO app_metadata(key,value)
VALUES ('schema','tre-pyq-bilingual-explanation-publication-gate-v220')
ON CONFLICT(key) DO UPDATE SET value=EXCLUDED.value;
