-- V221: Harden logical course identity, multi-child/parent commerce constraints,
-- remainder-only revenue-share checkout snapshots, verified order immutability,
-- and hot foreign-key indexes.

-- 1. Drop redundant pre-tenant/version indexes and fix multi-child parent indexes.
DROP INDEX IF EXISTS uq_course_payment_order_request_key;
DROP INDEX IF EXISTS uq_course_payment_order_student_tenant_open;
DROP INDEX IF EXISTS uq_course_payment_order_parent_tenant_open;
DROP INDEX IF EXISTS uq_course_payment_order_purchaser_tenant_idempotency;
DROP INDEX IF EXISTS uq_course_purchase_student_tenant_course;
DROP INDEX IF EXISTS uq_course_payment_order_open_tenant_parent;
DROP INDEX IF EXISTS uq_course_purchase_parent_course_tenant;
DROP INDEX IF EXISTS uq_parent_course_request_status_tenant;

-- Parent-only (student_id IS NULL) open-order and purchase uniqueness must not
-- block a parent from purchasing the same course for multiple distinct children.
CREATE UNIQUE INDEX uq_course_payment_order_open_tenant_parent
  ON course_payment_order(institution_id, purchaser_user_id, course_id)
  WHERE institution_id IS NOT NULL
    AND purchaser_user_id IS NOT NULL
    AND student_id IS NULL
    AND status IN ('CREATING', 'PENDING');

CREATE UNIQUE INDEX uq_course_purchase_parent_course_tenant
  ON course_purchase(institution_id, purchaser_user_id, course_id)
  WHERE institution_id IS NOT NULL
    AND purchaser_user_id IS NOT NULL
    AND student_id IS NULL;

-- Canonical v1 identity-scoped partial indexes for parent-held (student_id IS NULL) purchases/orders.
CREATE UNIQUE INDEX uq_course_payment_order_identity_parent_open_v1
  ON course_payment_order(institution_id, purchaser_user_id, course_identity_id)
  WHERE identity_contract_version = 1
    AND institution_id IS NOT NULL
    AND student_id IS NULL
    AND purchaser_user_id IS NOT NULL
    AND course_identity_id IS NOT NULL
    AND status IN ('CREATING', 'PENDING');

CREATE UNIQUE INDEX uq_course_payment_order_identity_parent_idempotency_v1
  ON course_payment_order(institution_id, purchaser_user_id, course_identity_id, client_request_key)
  WHERE identity_contract_version = 1
    AND institution_id IS NOT NULL
    AND student_id IS NULL
    AND purchaser_user_id IS NOT NULL
    AND course_identity_id IS NOT NULL;

CREATE UNIQUE INDEX uq_course_purchase_identity_parent_v1
  ON course_purchase(institution_id, purchaser_user_id, course_identity_id)
  WHERE identity_contract_version = 1
    AND institution_id IS NOT NULL
    AND student_id IS NULL
    AND purchaser_user_id IS NOT NULL
    AND course_identity_id IS NOT NULL;

-- 2. Update logical-course commerce uniqueness guard:
--    - Support PARENT (student_id IS NULL, purchaser_user_id IS NOT NULL) open orders cleanly.
--    - Also guard holder transfers on legacy v0 course_entitlement UPDATEs.
CREATE OR REPLACE FUNCTION qe_guard_logical_course_commerce_uniqueness()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
  tenant_id bigint := NEW.institution_id;
  identity_id bigint := NEW.course_identity_id;
  version_program_id bigint := NEW.course_id;
  v_student_id bigint;
  v_holder_user_id bigint;
  v_holder_student_id bigint;
  v_entitlement_holder_changed boolean := false;
BEGIN
  IF TG_TABLE_NAME = 'course_entitlement' AND TG_OP = 'UPDATE' THEN
    v_entitlement_holder_changed :=
      NEW.holder_student_id IS DISTINCT FROM OLD.holder_student_id
      OR NEW.holder_user_id IS DISTINCT FROM OLD.holder_user_id;
  END IF;

  IF NEW.identity_contract_version <> 1 AND NOT v_entitlement_holder_changed THEN
    RETURN NEW;
  END IF;

  IF NEW.identity_contract_version = 1 AND (tenant_id IS NULL OR identity_id IS NULL) THEN
    RAISE EXCEPTION 'COURSE_IDENTITY_REQUIRED: new commercial records require institution and logical course identity.'
      USING ERRCODE = '23514';
  END IF;

  IF TG_TABLE_NAME = 'course_payment_order' THEN
    IF NEW.status NOT IN ('CREATING', 'PENDING') THEN
      RETURN NEW;
    END IF;
    v_student_id := NEW.student_id;
    v_holder_user_id := NEW.purchaser_user_id;
    IF v_student_id IS NULL AND v_holder_user_id IS NULL THEN
      RAISE EXCEPTION 'COURSE_IDENTITY_HOLDER_REQUIRED: a new checkout requires its beneficiary learner or purchaser.'
        USING ERRCODE = '23514';
    END IF;

    PERFORM pg_advisory_xact_lock(hashtextextended(
      format('qe:course-checkout:%s:%s:%s:%s',
        tenant_id, identity_id, coalesce(v_student_id::text, '-'),
        CASE WHEN v_student_id IS NULL THEN coalesce(v_holder_user_id::text, '-') ELSE '-' END), 0));

    IF EXISTS (
      SELECT 1
      FROM course_payment_order prior
      WHERE prior.id IS DISTINCT FROM NEW.id
        AND prior.institution_id = tenant_id
        AND prior.status IN ('CREATING', 'PENDING')
        AND (
          prior.course_identity_id = identity_id
          OR qe_same_logical_course(prior.course_id, version_program_id)
        )
        AND (
          (v_student_id IS NOT NULL AND prior.student_id = v_student_id)
          OR (v_student_id IS NULL AND prior.student_id IS NULL AND prior.purchaser_user_id = v_holder_user_id)
        )
    ) THEN
      RAISE EXCEPTION 'COURSE_CHECKOUT_ALREADY_OPEN: an open checkout already exists for this learner and logical course.'
        USING ERRCODE = '23505';
    END IF;

    RETURN NEW;
  ELSIF TG_TABLE_NAME = 'course_purchase' THEN
    v_student_id := NEW.student_id;
    v_holder_user_id := NEW.purchaser_user_id;

    IF v_student_id IS NULL AND v_holder_user_id IS NULL THEN
      RAISE EXCEPTION 'COURSE_IDENTITY_HOLDER_REQUIRED: a new purchase requires a learner or purchaser.'
        USING ERRCODE = '23514';
    END IF;

    PERFORM pg_advisory_xact_lock(hashtextextended(
      format('qe:course-purchase:%s:%s:%s:%s',
        tenant_id, identity_id, coalesce(v_student_id::text, '-'), coalesce(v_holder_user_id::text, '-')), 0));

    IF EXISTS (
      SELECT 1
      FROM course_purchase prior
      WHERE prior.id IS DISTINCT FROM NEW.id
        AND prior.institution_id = tenant_id
        AND (
          prior.course_identity_id = identity_id
          OR qe_same_logical_course(prior.course_id, version_program_id)
        )
        AND (
          (v_student_id IS NOT NULL AND prior.student_id = v_student_id)
          OR (v_student_id IS NULL AND v_holder_user_id IS NOT NULL
              AND prior.student_id IS NULL AND prior.purchaser_user_id = v_holder_user_id)
        )
    ) THEN
      RAISE EXCEPTION 'COURSE_ALREADY_PURCHASED: this learner or purchaser already has a purchase for the logical course in this institution.'
        USING ERRCODE = '23505';
    END IF;

    RETURN NEW;
  ELSIF TG_TABLE_NAME = 'course_entitlement' THEN
    IF identity_id IS NULL AND version_program_id IS NOT NULL THEN
      SELECT p.course_identity_id INTO identity_id
      FROM curriculum_program p
      WHERE p.id = version_program_id;
    END IF;

    v_holder_user_id := NEW.holder_user_id;
    v_holder_student_id := NEW.holder_student_id;

    IF NEW.source_purchase_id IS NOT NULL AND TG_OP = 'INSERT' AND EXISTS (
      SELECT 1
      FROM course_entitlement prior
      WHERE prior.source_purchase_id = NEW.source_purchase_id
    ) THEN
      IF EXISTS (
        SELECT 1
        FROM course_entitlement prior
        WHERE prior.source_purchase_id = NEW.source_purchase_id
          AND prior.institution_id IS NOT DISTINCT FROM tenant_id
          AND prior.course_id = version_program_id
          AND prior.course_identity_id IS NOT DISTINCT FROM identity_id
          AND prior.holder_user_id IS NOT DISTINCT FROM v_holder_user_id
          AND prior.holder_student_id IS NOT DISTINCT FROM v_holder_student_id
      ) THEN
        RETURN NEW;
      END IF;
      RAISE EXCEPTION 'COURSE_ENTITLEMENT_SOURCE_PURCHASE_MISMATCH: an existing purchase cannot be linked to different ownership facts.'
        USING ERRCODE = '23514';
    END IF;

    IF v_holder_student_id IS NULL AND v_holder_user_id IS NULL THEN
      RAISE EXCEPTION 'COURSE_IDENTITY_HOLDER_REQUIRED: a new entitlement requires a holder.'
        USING ERRCODE = '23514';
    END IF;

    IF tenant_id IS NULL THEN
      RETURN NEW;
    END IF;

    IF v_holder_student_id IS NOT NULL THEN
      PERFORM pg_advisory_xact_lock(hashtextextended(
        format('qe:course-holder-student:%s:%s:%s', tenant_id, coalesce(identity_id::text, version_program_id::text), v_holder_student_id), 0));
    END IF;
    IF v_holder_user_id IS NOT NULL THEN
      PERFORM pg_advisory_xact_lock(hashtextextended(
        format('qe:course-holder-user:%s:%s:%s', tenant_id, coalesce(identity_id::text, version_program_id::text), v_holder_user_id), 0));
    END IF;

    IF EXISTS (
      SELECT 1
      FROM course_entitlement prior
      WHERE prior.id IS DISTINCT FROM NEW.id
        AND prior.institution_id = tenant_id
        AND (
          (identity_id IS NOT NULL AND prior.course_identity_id = identity_id)
          OR qe_same_logical_course(prior.course_id, version_program_id)
        )
        AND (
          (v_holder_student_id IS NOT NULL AND (
            prior.holder_student_id = v_holder_student_id
            OR prior.holder_user_id = (
              SELECT st.user_account_id FROM student st WHERE st.id = v_holder_student_id
            )
          ))
          OR
          (v_holder_user_id IS NOT NULL AND (
            prior.holder_user_id = v_holder_user_id
            OR EXISTS (
              SELECT 1 FROM student held_student
              WHERE held_student.id = prior.holder_student_id
                AND held_student.user_account_id = v_holder_user_id
            )
          ))
        )
    ) THEN
      RAISE EXCEPTION 'COURSE_ALREADY_OWNED: an entitlement already exists for this holder and logical course in this institution.'
        USING ERRCODE = '23505';
    END IF;

    RETURN NEW;
  END IF;

  RETURN NEW;
END
$function$;

-- 3. Prevent accidental v1 -> v0 contract bypass on new course_purchase & course_entitlement inserts
--    (while still permitting explicit v0 reconciliation of historical v0 orders).
CREATE OR REPLACE FUNCTION qe_require_current_course_commerce_contract_v221()
RETURNS trigger
LANGUAGE plpgsql
AS $qe_v221$
DECLARE
  v_parent_version smallint;
BEGIN
  IF NEW.identity_contract_version = 1 THEN
    RETURN NEW;
  END IF;

  IF TG_TABLE_NAME = 'course_purchase' THEN
    IF NEW.order_id IS NOT NULL THEN
      SELECT o.identity_contract_version INTO v_parent_version
      FROM course_payment_order o
      WHERE o.id = NEW.order_id;
    END IF;
    IF v_parent_version IS NULL OR v_parent_version = 1 THEN
      RAISE EXCEPTION 'New course purchases for v1 orders must use canonical course identity contract v1.'
        USING ERRCODE = '23514';
    END IF;
  ELSIF TG_TABLE_NAME = 'course_entitlement' THEN
    IF NEW.source_purchase_id IS NOT NULL THEN
      SELECT cp.identity_contract_version INTO v_parent_version
      FROM course_purchase cp
      WHERE cp.id = NEW.source_purchase_id;
    END IF;
    IF v_parent_version IS NULL OR v_parent_version = 1 THEN
      RAISE EXCEPTION 'New course entitlements for v1 purchases must use canonical course identity contract v1.'
        USING ERRCODE = '23514';
    END IF;
  END IF;

  RETURN NEW;
END;
$qe_v221$;

DROP TRIGGER IF EXISTS trg_qe_current_course_purchase_contract_v221 ON course_purchase;
CREATE TRIGGER trg_qe_current_course_purchase_contract_v221
BEFORE INSERT ON course_purchase
FOR EACH ROW EXECUTE FUNCTION qe_require_current_course_commerce_contract_v221();

DROP TRIGGER IF EXISTS trg_qe_current_course_entitlement_contract_v221 ON course_entitlement;
CREATE TRIGGER trg_qe_current_course_entitlement_contract_v221
BEFORE INSERT ON course_entitlement
FOR EACH ROW EXECUTE FUNCTION qe_require_current_course_commerce_contract_v221();

-- 4. Allow remainder-only revenue-share policies (recipients = []) in V211 checkout snapshot guard.
ALTER TABLE course_payment_order
  DROP CONSTRAINT IF EXISTS ck_course_order_v1_locked_financial_facts;

ALTER TABLE course_payment_order
  ADD CONSTRAINT ck_course_order_v1_locked_financial_facts
  CHECK (
    identity_contract_version <> 1
    OR status NOT IN ('CREATING', 'PENDING', 'VERIFIED')
    OR (
      institution_id IS NOT NULL
      AND institution_offer_id IS NOT NULL
      AND course_identity_id IS NOT NULL
      AND offer_price_paise IS NOT NULL
      AND listed_price_paise IS NOT NULL
      AND taxable_value_paise IS NOT NULL
      AND output_tax_paise IS NOT NULL
      AND tax_profile_id IS NOT NULL
      AND revenue_share_policy_id IS NOT NULL
      AND tax_calculation_snapshot IS NOT NULL
      AND jsonb_typeof(tax_calculation_snapshot) = 'object'
      AND tax_calculation_snapshot ? 'customerPayablePaise'
      AND tax_calculation_snapshot ? 'listedPricePaise'
      AND tax_calculation_snapshot ? 'taxProfileId'
      AND tax_calculation_snapshot ? 'taxableValuePaise'
      AND tax_calculation_snapshot ? 'outputTaxPaise'
      AND tax_calculation_snapshot ? 'discountPaise'
      AND tax_calculation_snapshot->>'customerPayablePaise' IS NOT DISTINCT FROM offer_price_paise::text
      AND tax_calculation_snapshot->>'listedPricePaise' IS NOT DISTINCT FROM listed_price_paise::text
      AND tax_calculation_snapshot->>'taxProfileId' IS NOT DISTINCT FROM tax_profile_id::text
      AND tax_calculation_snapshot->>'taxableValuePaise' IS NOT DISTINCT FROM taxable_value_paise::text
      AND tax_calculation_snapshot->>'outputTaxPaise' IS NOT DISTINCT FROM output_tax_paise::text
      AND tax_calculation_snapshot->>'discountPaise' IS NOT DISTINCT FROM discount_amount_paise::text
      AND revenue_share_policy_snapshot IS NOT NULL
      AND jsonb_typeof(revenue_share_policy_snapshot) = 'object'
      AND revenue_share_policy_snapshot ? 'policyId'
      AND jsonb_typeof(revenue_share_policy_snapshot->'recipients') = 'array'
      AND revenue_share_policy_snapshot->>'policyId' IS NOT DISTINCT FROM revenue_share_policy_id::text
      AND buyer_snapshot IS NOT NULL
      AND jsonb_typeof(buyer_snapshot) = 'object'
      AND buyer_snapshot <> '{}'::jsonb
      AND discount_snapshot IS NOT NULL
      AND jsonb_typeof(discount_snapshot) = 'object'
      AND discount_snapshot ? 'discountPaise'
      AND discount_snapshot->>'discountPaise' IS NOT DISTINCT FROM discount_amount_paise::text
      AND (
        (
          discount_offer_id IS NULL
          AND discount_amount_paise = 0
          AND discount_reference IS NULL
          AND tax_calculation_snapshot->>'discountOfferId' IS NOT DISTINCT FROM '0'
          AND tax_calculation_snapshot->>'discountCode' IS NULL
          AND discount_snapshot->>'discountType' IS NOT DISTINCT FROM 'NONE'
          AND NOT (discount_snapshot ? 'discountOfferId')
          AND NOT (discount_snapshot ? 'code')
        )
        OR
        (
          discount_offer_id IS NOT NULL
          AND discount_amount_paise > 0
          AND discount_reference IS NOT NULL
          AND tax_calculation_snapshot->>'discountOfferId' IS NOT DISTINCT FROM discount_offer_id::text
          AND discount_snapshot->>'discountOfferId' IS NOT DISTINCT FROM discount_offer_id::text
          AND tax_calculation_snapshot->>'discountCode' IS NOT DISTINCT FROM discount_reference
          AND discount_snapshot->>'code' IS NOT DISTINCT FROM discount_reference
        )
      )
    )
  ) NOT VALID;

-- 5. Key pending parent purchase requests by logical course identity as well.
ALTER TABLE parent_course_purchase_request
  ADD COLUMN IF NOT EXISTS course_identity_id bigint REFERENCES institution_course_identity(id);

UPDATE parent_course_purchase_request req
SET course_identity_id = program.course_identity_id
FROM curriculum_program program
WHERE program.id = req.course_id
  AND program.course_identity_id IS NOT NULL
  AND req.course_identity_id IS NULL;

CREATE OR REPLACE FUNCTION qe_sync_parent_purchase_request_identity()
RETURNS trigger
LANGUAGE plpgsql
AS $qe_req$
DECLARE
  program_identity_id bigint;
BEGIN
  SELECT p.course_identity_id INTO program_identity_id
  FROM curriculum_program p
  WHERE p.id = NEW.course_id;

  IF NEW.course_identity_id IS NULL THEN
    NEW.course_identity_id := program_identity_id;
  ELSIF program_identity_id IS NOT NULL AND NEW.course_identity_id IS DISTINCT FROM program_identity_id THEN
    RAISE EXCEPTION 'COURSE_IDENTITY_MISMATCH: parent_course_purchase_request.course_identity_id disagrees with curriculum_program.'
      USING ERRCODE = '23514';
  END IF;
  RETURN NEW;
END;
$qe_req$;

DROP TRIGGER IF EXISTS trg_qe_parent_purchase_request_identity ON parent_course_purchase_request;
CREATE TRIGGER trg_qe_parent_purchase_request_identity
BEFORE INSERT OR UPDATE OF course_id, course_identity_id
ON parent_course_purchase_request
FOR EACH ROW EXECUTE FUNCTION qe_sync_parent_purchase_request_identity();

CREATE UNIQUE INDEX IF NOT EXISTS uq_parent_course_purchase_request_identity_pending
  ON parent_course_purchase_request(institution_id, guardian_user_id, student_id, course_identity_id)
  WHERE status = 'PENDING'
    AND institution_id IS NOT NULL
    AND course_identity_id IS NOT NULL;

-- 6. Harden VERIFIED order immutability: freeze product, tenant, holder, status, and currency too.
CREATE OR REPLACE FUNCTION lock_verified_course_order_financial_snapshot()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF OLD.status = 'VERIFIED' AND (
    NEW.status IS DISTINCT FROM OLD.status
    OR ROW(
      NEW.institution_id, NEW.institution_offer_id, NEW.course_id, NEW.course_identity_id,
      NEW.student_id, NEW.purchaser_user_id, NEW.offer_price_paise, NEW.currency,
      NEW.provider_order_id,
      NEW.listed_price_paise, NEW.discount_offer_id, NEW.discount_amount_paise, NEW.discount_reference,
      NEW.discount_snapshot, NEW.tax_profile_id, NEW.taxable_value_paise, NEW.output_tax_paise,
      NEW.tax_calculation_snapshot, NEW.buyer_snapshot, NEW.captured_amount_paise, NEW.captured_at,
      NEW.revenue_share_policy_id, NEW.revenue_share_policy_snapshot
    ) IS DISTINCT FROM ROW(
      OLD.institution_id, OLD.institution_offer_id, OLD.course_id, OLD.course_identity_id,
      OLD.student_id, OLD.purchaser_user_id, OLD.offer_price_paise, OLD.currency,
      OLD.provider_order_id,
      OLD.listed_price_paise, OLD.discount_offer_id, OLD.discount_amount_paise, OLD.discount_reference,
      OLD.discount_snapshot, OLD.tax_profile_id, OLD.taxable_value_paise, OLD.output_tax_paise,
      OLD.tax_calculation_snapshot, OLD.buyer_snapshot, OLD.captured_amount_paise, OLD.captured_at,
      OLD.revenue_share_policy_id, OLD.revenue_share_policy_snapshot
    )
    OR (OLD.provider_payment_id IS NOT NULL AND NEW.provider_payment_id IS DISTINCT FROM OLD.provider_payment_id)
    OR (OLD.fiscal_document_id IS NOT NULL AND NEW.fiscal_document_id IS DISTINCT FROM OLD.fiscal_document_id)
  ) THEN
    RAISE EXCEPTION 'Verified course-order financial facts are immutable; use a fiscal adjustment'
      USING ERRCODE = '23514';
  END IF;
  RETURN NEW;
END;
$$;

-- 7. Add missing hot FK and lookup indexes.
CREATE INDEX IF NOT EXISTS idx_auth_session_user_id
  ON auth_session(user_id) WHERE user_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_auth_session_student_id
  ON auth_session(student_id) WHERE student_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_institution_course_release_program
  ON institution_course_release(program_id);
CREATE INDEX IF NOT EXISTS idx_institution_course_assignment_release
  ON institution_course_assignment(course_release_id);
CREATE INDEX IF NOT EXISTS idx_course_payment_order_target_student
  ON course_payment_order(target_student_id) WHERE target_student_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_course_payment_order_discount_offer
  ON course_payment_order(discount_offer_id) WHERE discount_offer_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_course_payment_order_identity_id
  ON course_payment_order(course_identity_id) WHERE course_identity_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_course_purchase_identity_id
  ON course_purchase(course_identity_id) WHERE course_identity_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_course_entitlement_identity_id
  ON course_entitlement(course_identity_id) WHERE course_identity_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_student_lesson_progress_course
  ON student_lesson_progress(course_id) WHERE course_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_curriculum_program_supersedes
  ON curriculum_program(supersedes_program_id) WHERE supersedes_program_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_revenue_share_allocation_policy
  ON revenue_share_allocation(policy_id);
CREATE INDEX IF NOT EXISTS idx_fiscal_document_gst_registration
  ON fiscal_document(gst_registration_id) WHERE gst_registration_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_fiscal_document_original_document
  ON fiscal_document(original_document_id) WHERE original_document_id IS NOT NULL;

INSERT INTO app_metadata(key, value)
VALUES ('schema', 'course-identity-commerce-and-index-hardening-v221')
ON CONFLICT(key) DO UPDATE SET value = excluded.value;
