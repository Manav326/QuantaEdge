"""Offline tests for the TRE-4 draft course importer; these tests do not touch PostgreSQL."""
from __future__ import annotations

import importlib.util
import json
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / "scripts" / "import_tre4_course.py"
SPEC = importlib.util.spec_from_file_location("import_tre4_course", SCRIPT)
assert SPEC and SPEC.loader
import_tre4_course = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(import_tre4_course)


class FakeCursor:
    def __init__(self, rows):
        self.rows = list(rows)
        self.statements = []
        self.rowcount = 1

    def execute(self, sql, params=None):
        self.statements.append((sql, params))

    def fetchone(self):
        return self.rows.pop(0) if self.rows else None

    def fetchall(self):
        row = self.rows.pop(0) if self.rows else []
        if row is None:
            return []
        if isinstance(row, list):
            return row
        return [row]


class Tre4ImporterTests(unittest.TestCase):
    def test_import_target_is_a_separate_logical_course_from_rejected_tre4(self):
        self.assertEqual(
            import_tre4_course.COURSE_TITLE,
            "BPSC TRE Computer Science — Previous-Year Practice Series",
        )
        self.assertEqual(import_tre4_course.COURSE_CODE_SUFFIX, "BPSC_TRE_CS_PYQ_SERIES")
        self.assertEqual(import_tre4_course.COURSE_VERSION, "BPSC-TRE-CS-PYQ-SERIES")
        self.assertNotEqual(import_tre4_course.COURSE_CODE_SUFFIX, "TRE4")
        self.assertNotEqual(import_tre4_course.COURSE_VERSION, "BPSC-TRE-4")

        cursor = FakeCursor([[], [], (901,), (777, "INS-QE-BPSC_TRE_CS_PYQ_SERIES")])
        course_id, _, created = import_tre4_course.get_or_create_course(cursor, 42)

        self.assertEqual(course_id, 777)
        self.assertTrue(created)
        lookup_sql, lookup_params = cursor.statements[0]
        self.assertIn("WHERE code=%s AND curriculum_version=%s", lookup_sql)
        self.assertEqual(
            lookup_params,
            ("I42_BPSC_TRE_CS_PYQ_SERIES", "BPSC-TRE-CS-PYQ-SERIES"),
        )
        self.assertEqual(cursor.statements[1][1], (42, "BPSC_TRE_CS_PYQ_SERIES"))

    def test_source_institution_uses_stable_tenant_code_not_editable_display_name(self):
        cursor = FakeCursor([[(42, "ACTIVE", "QuantaEdge Bihar")]])

        institution_id = import_tre4_course.resolve_quantaedge_source_institution(cursor)

        self.assertEqual(institution_id, 42)
        sql = "\n".join(statement for statement, _ in cursor.statements)
        self.assertIn("tenant_code='QUANTA-EDGE'", sql)
        self.assertNotIn("display_name='QuantaEdge'", sql)

    def test_source_institution_missing_has_actionable_error_and_is_not_created(self):
        cursor = FakeCursor([[]])

        with self.assertRaisesRegex(
            import_tre4_course.ImportErrorSafe, "No institution_tenant row exists.*V125"
        ):
            import_tre4_course.resolve_quantaedge_source_institution(cursor)
        self.assertEqual(len(cursor.statements), 1)
        self.assertNotIn("INSERT", cursor.statements[0][0].upper())

    def test_inactive_source_institution_must_be_reactivated_through_hrms(self):
        cursor = FakeCursor([[(42, "SUSPENDED", "QuantaEdge")]])

        with self.assertRaisesRegex(
            import_tre4_course.ImportErrorSafe, "SUSPENDED.*authorized HRMS/platform institution"
        ):
            import_tre4_course.resolve_quantaedge_source_institution(cursor)
        self.assertEqual(len(cursor.statements), 1)

    def test_unlinked_legacy_course_is_not_repaired_in_place(self):
        cursor = FakeCursor([
            ("BPSC TRE Computer Science — Previous-Year Practice Series", "ASSESSMENT", None, None, None, None, "ACTIVE"),
        ])
        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "obsolete/orphan graph"):
            import_tre4_course.ensure_course_identity(cursor, 42, 777)
        self.assertEqual(len(cursor.statements), 1)
        self.assertNotIn("INSERT INTO institution_course_identity", cursor.statements[0][0])
    def test_course_is_created_with_stable_identity_before_its_graph(self):
        cursor = FakeCursor([[], [], (901,), (777, "INS-QE-BPSC_TRE_CS_PYQ_SERIES")])
        course_id, public_id, created = import_tre4_course.get_or_create_course(cursor, 42)

        self.assertEqual(course_id, 777)
        self.assertEqual(public_id, "INS-QE-BPSC_TRE_CS_PYQ_SERIES")
        self.assertTrue(created)
        statements = [statement for statement, _ in cursor.statements]
        sql = "\\n".join(statements)
        identity_insert = next(i for i, statement in enumerate(statements) if "INSERT INTO institution_course_identity" in statement)
        program_insert = next(i for i, statement in enumerate(statements) if "INSERT INTO curriculum_program" in statement)
        self.assertLess(identity_insert, program_insert)
        self.assertIn("class_id,code,display_name", sql)
        self.assertIn("VALUES (NULL,%s,%s,'BPSC_TRE'", sql)
        self.assertIn("course_type_code,course_identity_id,content_version_no", sql)
        self.assertIn("'ASSESSMENT'", sql)
        self.assertNotIn("curriculum_class", sql)
    def test_class_bound_series_course_is_not_rewritten_in_place(self):
        cursor = FakeCursor([[(777, "BPSC TRE Computer Science — Previous-Year Practice Series", "ACTIVE", "INS-QE-BPSC_TRE_CS_PYQ_SERIES", 123, "ASSESSMENT", None)]])
        with self.assertRaises(import_tre4_course.ImportErrorSafe):
            import_tre4_course.get_or_create_course(cursor, 42)
        self.assertEqual(len(cursor.statements), 1)

    def test_new_test_pack_links_one_assessment_without_k12_chapter(self):
        paper = {
            "cycle": "TRE 1.0",
            "package_id": "tre4-bpsc-tre-1-0-computer-science",
            "package_version": "1.0.0",
            "package_sha256": "a" * 64,
        }
        cursor = FakeCursor([[], ("DRAFT",), None, (501,)])
        pack_id, created = import_tre4_course.ensure_test_pack(cursor, 42, 777, 901, paper)

        self.assertEqual(pack_id, 501)
        self.assertTrue(created)
        sql = "\n".join(statement for statement, _ in cursor.statements)
        self.assertIn("INSERT INTO course_assessment_pack(", sql)
        self.assertIn("INSERT INTO course_assessment_pack_item", sql)
        self.assertIn("VALUES (%s,%s,1,'PREVIOUS_YEAR_PAPER')", sql)

    def test_matching_test_pack_is_reused_when_test_publication_state_differs(self):
        paper = {
            "cycle": "TRE 1.0",
            "package_id": "tre4-bpsc-tre-1-0-computer-science",
            "package_version": "1.0.0",
            "package_sha256": "a" * 64,
            "source_url": "https://example.test/tre1.pdf",
        }
        title = "BPSC TRE 1.0 — Computer Science Previous-Year Paper"
        cursor = FakeCursor([
            [(501, 42, title, "DRAFT", "a" * 64)],
            [(901, 1, "PREVIOUS_YEAR_PAPER")],
            ("PUBLISHED", "tre4-bpsc-tre-1-0-computer-science", "1.0.0", "a" * 64,
             "PREVIOUS_YEAR_PAPER", "PREVIOUS_YEAR_PAPER", None, None, "TRE 1.0",
             "https://example.test/tre1.pdf"),
        ])
        pack_id, created = import_tre4_course.ensure_test_pack(cursor, 42, 777, 901, paper)

        self.assertEqual(pack_id, 501)
        self.assertFalse(created)
        self.assertEqual(len(cursor.statements), 3)

    def test_test_inserts_are_course_level_and_mark_portable_type(self):
        paper = {
            "cycle": "TRE 1.0",
            "package_id": "tre4-bpsc-tre-1-0-computer-science",
            "package_version": "1.0.0",
            "package_sha256": "a" * 64,
            "title": "BPSC TRE 1.0 — Computer Science Previous-Year Practice Test",
            "duration_minutes": 120,
            "negative_marking_fraction": 0.25,
            "source_url": "https://example.test/tre1.pdf",
            "question_snapshots": [],
        }
        cursor = FakeCursor([[], (901,)])
        assessment_id, created = import_tre4_course.insert_assessment(cursor, 777, paper)

        self.assertEqual(assessment_id, 901)
        self.assertTrue(created)
        insert_sql = next(sql for sql, _ in cursor.statements if "INSERT INTO assessment(" in sql)
        self.assertIn("VALUES (%s,%s,%s,NULL,NULL", insert_sql)
        self.assertIn("portable_assessment_type", insert_sql)
        self.assertIn("'PREVIOUS_YEAR_PAPER')", insert_sql)

    def test_class_bound_assessment_is_not_reused_by_classless_import(self):
        paper = {
            "cycle": "TRE 1.0",
            "package_id": "tre4-bpsc-tre-1-0-computer-science",
            "package_version": "1.0.0",
            "package_sha256": "a" * 64,
            "title": "BPSC TRE 1.0 — Computer Science Previous-Year Practice Test",
            "duration_minutes": 120,
            "negative_marking_fraction": 0.25,
            "source_url": "https://example.test/tre1.pdf",
            "question_snapshots": [],
        }
        cursor = FakeCursor([
            [(901, paper["title"], "DRAFT", "a" * 64, 0, 22, 33,
              "PREVIOUS_YEAR_PAPER", "PREVIOUS_YEAR_PAPER", "TRE 1.0", paper["source_url"])]
        ])

        with self.assertRaises(import_tre4_course.ImportErrorSafe):
            import_tre4_course.insert_assessment(cursor, 777, paper)
        self.assertEqual(len(cursor.statements), 1)

    def test_identity_with_an_existing_version_is_not_reused_for_a_second_v1_graph(self):
        cursor = FakeCursor([
            [],
            [(901, "BPSC TRE Computer Science — Previous-Year Practice Series", "ASSESSMENT", "ACTIVE")],
            (1,),
        ])
        with self.assertRaisesRegex(
            import_tre4_course.ImportErrorSafe, "already has a course graph"
        ):
            import_tre4_course.get_or_create_course(cursor, 42)
        self.assertEqual(len(cursor.statements), 3)
        self.assertNotIn("INSERT INTO curriculum_program", "\\n".join(s for s, _ in cursor.statements))
    def test_existing_source_owned_series_identity_is_reused_without_mutation(self):
        cursor = FakeCursor([
            ("BPSC TRE Computer Science — Previous-Year Practice Series", "ASSESSMENT", 901, 42, "BPSC_TRE_CS_PYQ_SERIES", "ASSESSMENT", "ACTIVE"),
        ])
        identity_id = import_tre4_course.ensure_course_identity(cursor, 42, 777)
        self.assertEqual(identity_id, 901)
        self.assertEqual(len(cursor.statements), 1)

    def test_generic_assessment_readiness_is_not_tre_specific(self):
        migration = SCRIPT.parents[1] / "services" / "api" / "src" / "main" / "resources" / "db" / "migration" / "V199__assessment_only_readiness_uses_test_packs.sql"
        sql = migration.read_text(encoding="utf-8")
        generic_start = sql.index("CREATE OR REPLACE FUNCTION assessment_only_course_ready")
        tre_start = sql.index("-- Import-specific contract:")
        generic = sql[generic_start:tre_start]
        tre_specific = sql[tre_start:]

        self.assertIn("course_assessment_pack_item", generic)
        self.assertNotIn("TRE 3.0", generic)
        self.assertIn("CREATE OR REPLACE FUNCTION tre4_source_package_ready", tre_specific)
        self.assertIn("'TRE 1.0'::varchar", tre_specific)
        self.assertIn("'TRE 2.0'::varchar", tre_specific)
        self.assertIn("'TRE 3.0'::varchar", tre_specific)
        self.assertIn("150", tre_specific)

    def test_marketplace_publish_readiness_is_generic_for_assessment_courses(self):
        migration = SCRIPT.parents[1] / "services" / "api" / "src" / "main" / "resources" / "db" / "migration" / "V200__generic_assessment_publish_readiness.sql"
        sql = migration.read_text(encoding="utf-8")
        function_start = sql.index("CREATE OR REPLACE FUNCTION assessment_only_course_publish_ready")
        function_end = sql.index("INSERT INTO app_metadata", function_start)
        publish_ready = sql[function_start:function_end]

        self.assertIn("assessment_only_course_ready(p_program_id)", publish_ready)
        self.assertIn("pack.status='PUBLISHED'", publish_ready)
        self.assertIn("pack.status<>'PUBLISHED'", publish_ready)
        self.assertIn("a.status='PUBLISHED'", publish_ready)
        self.assertIn("a.status<>'PUBLISHED'", publish_ready)
        self.assertNotIn("tre4-bpsc", publish_ready)
        self.assertNotIn("TRE 1.0", publish_ready)
        self.assertNotIn("TRE 2.0", publish_ready)
        self.assertNotIn("TRE 3.0", publish_ready)

    def test_verified_release_fingerprint_gate_avoids_rehashing_current_releases(self):
        migration = SCRIPT.parents[1] / "services" / "api" / "src" / "main" / "resources" / "db" / "migration" / "V201__avoid_repeat_fingerprints_for_verified_releases.sql"
        sql = migration.read_text(encoding="utf-8")
        self.assertIn("course_release_fingerprint_current", sql)
        self.assertIn("flyway_schema_history", sql)
        self.assertIn("version='196' AND success=true", sql)
        self.assertIn("p_release_updated_at >= v_v196_cutoff - interval '1 minute'", sql)
        self.assertIn("RETURN false;", sql)
        self.assertIn("V180 makes the corresponding content graph immutable", sql)
        helper = sql[sql.index("CREATE OR REPLACE FUNCTION course_release_fingerprint_current"):sql.index("COMMENT ON FUNCTION course_release_fingerprint_current")]
        self.assertNotIn("course_content_fingerprint(", helper,
                         "Marketplace reads must not rehash pre-V196 graphs.")

    def test_course_fingerprint_aggregates_compact_row_hashes(self):
        migration = SCRIPT.parents[1] / "services" / "api" / "src" / "main" / "resources" / "db" / "migration" / "V203__compact_course_release_fingerprint.sql"
        sql = migration.read_text(encoding="utf-8")
        function_start = sql.index("CREATE OR REPLACE FUNCTION course_content_fingerprint")
        function_end = sql.index("COMMENT ON FUNCTION course_content_fingerprint", function_start)
        function = sql[function_start:function_end]

        self.assertIn("content_rows AS NOT MATERIALIZED", function)
        self.assertIn("md5(row_json)", function)
        self.assertIn("ORDER BY entity_type,entity_id", function)
        for entity in ("'lesson-block'", "'question-option'", "'assessment-pack-item'", "'source-book-page'"):
            self.assertIn(entity, function)
        self.assertNotIn("entity_type||':'||entity_id||':'||row_json", function,
                         "Do not aggregate full JSON course rows into one large string.")

    def test_expected_primary_booklet_counts(self):
        self.assertEqual(import_tre4_course.expected_question_count("TRE 1.0"), 120)
        self.assertEqual(import_tre4_course.expected_question_count("TRE 2.0"), 150)
        self.assertEqual(import_tre4_course.expected_question_count("TRE 3.0"), 150)

    def test_question_snapshot_preserves_bilingual_options_and_review_gates(self):
        row = {
            "source_question_number": 71,
            "section_code": "COMPUTER_SCIENCE",
            "source_variants": {
                "en": {
                    "prompt_i18n": "Which option is correct?",
                    "options": [
                        {"key": "A", "text_i18n": "Alpha", "content_kind": "PROSE"},
                        {"key": "B", "text_i18n": "Beta", "content_kind": "PROSE"},
                    ],
                },
                "hi": {
                    "prompt_i18n": "कौन सा विकल्प सही है?",
                    "options": [
                        {"key": "A", "text_i18n": "अल्फा"},
                        {"key": "B", "text_i18n": "बीटा"},
                    ],
                },
            },
            "review_flags": ["EXAMPLE_REVIEW_FLAG"],
        }
        snapshot = import_tre4_course.build_question_snapshot(
            row, "TRE 1.0", "data/TRE-Papres/sources/example.pdf", "a" * 64
        )
        self.assertEqual(snapshot["prompt_i18n"]["hi"], "कौन सा विकल्प सही है?")
        self.assertEqual(snapshot["options"][0]["text_i18n"], {"en": "Alpha", "hi": "अल्फा"})
        self.assertEqual(snapshot["answer_payload"], {"kind": "UNRESOLVED", "value": None})
        self.assertEqual(snapshot["question_review_status"], "PENDING_HUMAN_REVIEW")
        self.assertEqual(snapshot["section_result_policy"], "SCORED")

    def test_language_qualifying_questions_are_not_counted_in_aggregate_score(self):
        row = {
            "source_question_number": "H-9",
            "section_code": "LANGUAGE_QUALIFYING",
            "native_language_only": True,
            "source_variants": {
                "hi": {"prompt_i18n": "यह एक स्रोत प्रश्न है।", "options": []},
            },
        }
        snapshot = import_tre4_course.build_question_snapshot(
            row, "TRE 3.0", "data/TRE-Papres/sources/example.pdf", "b" * 64
        )
        self.assertEqual(snapshot["section_result_policy"], "QUALIFYING_ONLY")
        self.assertTrue(snapshot["native_language_only"])

    def test_empty_prompt_fails_closed(self):
        with self.assertRaises(import_tre4_course.ImportErrorSafe):
            import_tre4_course.build_question_snapshot(
                {"source_question_number": 3, "section_code": "COMPUTER_SCIENCE", "source_variants": {}},
                "TRE 1.0", "source.pdf", "c" * 64
            )

    def test_normalizer_preserves_code_indentation_and_internal_newlines(self):
        raw = "    SELECT *\r\n    FROM question\r\n"
        self.assertEqual(import_tre4_course.norm_text(raw), "    SELECT *\n    FROM question")

    def test_exact_tre3_identity_set_preserves_all_30_language_items(self):
        expected = import_tre4_course.EXPECTED_SOURCE_IDENTITIES["TRE 3.0"]["LANGUAGE_QUALIFYING"]
        self.assertEqual(len(expected), 30)
        self.assertEqual(expected, {f"E-{n}" for n in range(1, 9)} | {f"H-{n}" for n in range(9, 31)})

    def test_inventory_validator_rejects_duplicate_identity(self):
        valid = [
            {"question_id": "q-1", "source_question_number": 1, "section_code": "GENERAL_STUDIES"},
            {"question_id": "q-1-dup", "source_question_number": 1, "section_code": "GENERAL_STUDIES"},
        ]
        with self.assertRaises(import_tre4_course.ImportErrorSafe):
            import_tre4_course.validate_question_inventory("TRE 1.0", valid)

    def test_hash_is_stable_for_dictionary_key_order(self):
        first = {"b": 2, "a": 1}
        second = {"a": 1, "b": 2}
        self.assertEqual(import_tre4_course.sha256_json(first), import_tre4_course.sha256_json(second))


    def test_importer_locks_latest_draft_and_checks_all_graph_freeze_gates(self):
        draft = (77, 2, "DRAFT", "a" * 64)
        cursor = FakeCursor([draft, None, None])

        result = import_tre4_course.lock_latest_draft_release(cursor, 42, 777)

        self.assertEqual(result, draft)
        self.assertEqual(len(cursor.statements), 3)
        self.assertIn("FOR UPDATE", cursor.statements[0][0])
        self.assertIn("ORDER BY release_version DESC,id DESC", cursor.statements[0][0])
        self.assertIn("IN_QUALITY_REVIEW", cursor.statements[1][0])
        self.assertIn("hrms_published_by_staff_id", cursor.statements[2][0])

    def test_importer_refuses_to_modify_any_non_draft_latest_release(self):
        for state in ("IN_QUALITY_REVIEW", "QUALITY_APPROVED", "SHAREABLE", "REJECTED", "WITHDRAWN", "LEGACY_MIGRATED"):
            with self.subTest(state=state):
                cursor = FakeCursor([(77, 2, state, "a" * 64)])
                with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, state):
                    import_tre4_course.lock_latest_draft_release(cursor, 42, 777)
                self.assertEqual(len(cursor.statements), 1)

    def test_importer_refuses_frozen_course_graph_even_when_latest_release_is_draft(self):
        cursor = FakeCursor([
            (88, 3, "DRAFT", "a" * 64),
            (44, "SHAREABLE"),
        ])

        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "immutable because release 44 is SHAREABLE"):
            import_tre4_course.lock_latest_draft_release(cursor, 42, 777)
        self.assertEqual(len(cursor.statements), 2)

    def test_importer_refuses_published_marketplace_graph_even_when_latest_release_is_draft(self):
        cursor = FakeCursor([
            (88, 3, "DRAFT", "a" * 64),
            None,
            (501, "PUBLISHED"),
        ])

        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "offer 501 has reached published state/history"):
            import_tre4_course.lock_latest_draft_release(cursor, 42, 777)
        self.assertEqual(len(cursor.statements), 3)

    def test_release_is_created_as_draft_before_any_submission(self):
        importer = SCRIPT.read_text(encoding="utf-8")

        self.assertIn("--submit-for-review", importer)
        self.assertIn("SET release_state='IN_QUALITY_REVIEW'", importer)
        self.assertIn("VALUES (%s,%s,1,'DRAFT',%s,NULL,NULL,NULL,false,NULL,now(),now())", importer)
        self.assertNotIn('initial_state = "IN_QUALITY_REVIEW"', importer)
        self.assertNotIn("release_state='IN_QUALITY_REVIEW' if", importer)
        self.assertIn('elif release_row is None:', importer)
        self.assertIn("first course release", importer)
        self.assertIn('"submittedForReview": str(release_state) == "IN_QUALITY_REVIEW"', importer)
        self.assertIn('"assessmentStatus": assessment_state', importer)
        self.assertIn('"testPackStatus": pack_state', importer)
        self.assertIn("questionReviewStatusCounts", importer)
        self.assertIn("answerReviewStatusCounts", importer)

    def test_importer_never_publishes_tests_or_packs_directly(self):
        importer = SCRIPT.read_text(encoding="utf-8")

        self.assertNotRegex(importer, r"UPDATE\s+assessment\s+SET\s+status\s*=\s*'PUBLISHED'")
        self.assertNotRegex(importer, r"UPDATE\s+course_assessment_pack\s+SET\s+status\s*=\s*'PUBLISHED'")
        self.assertIn("SELECT assessment_only_course_publish_ready(%s)", importer)
        self.assertIn("SELECT course_marketplace_content_type_ready(%s)", importer)
        self.assertIn("publish_ready = bool(publish_ready_row and publish_ready_row[0] is True)", importer)
        self.assertIn("if submit_for_review:", importer)
        self.assertIn("only DRAFT releases may be imported", importer)

    def test_draft_hindi_repair_is_loopback_only(self):
        for url in (
            "postgresql://user:pass@localhost:5432/quantaedge",
            "postgresql://user:pass@127.0.0.1:5432/quantaedge",
            "postgresql://user:pass@[::1]:5432/quantaedge",
        ):
            import_tre4_course.require_loopback_database_url(url)

        for url in (
            "postgresql://user:pass@qe-production.internal:5432/quantaedge",
            "postgresql://user:pass@db.example.com:5432/quantaedge",
            "https://example.com",
        ):
            with self.subTest(url=url), self.assertRaisesRegex(
                import_tre4_course.ImportErrorSafe, "restricted to localhost/loopback"
            ):
                import_tre4_course.require_loopback_database_url(url)

    def test_database_write_requires_known_hindi_ocr_regression_prompt(self):
        tre1 = {
            "cycle": "TRE 1.0",
            "question_snapshots": [{
                "source_question_number": 1,
                "prompt_i18n": {"hi": "तीन अंकों की कितनी संख्याएँ 5 से विभाज्य हैं?"},
                "hindi_prompt_reconstruction": {
                    "method": "TESSERACT_HINDI_OCR",
                    "status": "REQUIRES_HUMAN_REVIEW",
                },
            }],
        }
        tre3 = {
            "cycle": "TRE 3.0",
            "question_snapshots": [{
                "source_question_number": "H-9",
                "prompt_i18n": {"hi": "रतन ने दौड़कर अजय को क्यों रोकना चाहा?"},
                "hindi_prompt_reconstruction": {
                    "method": "TESSERACT_HINDI_OCR",
                    "status": "REQUIRES_HUMAN_REVIEW",
                },
                "stimulus_i18n": {"hi": "रतन और अजय एक ही स्कूल के छात्र थे। रतन गरीब था और अजय धनी।"},
                "hindi_stimulus_reconstruction": {
                    "method": "TESSERACT_HINDI_OCR",
                    "status": "REQUIRES_HUMAN_REVIEW",
                    "raw_legacy_text": "aVZ Am¡a AO¶ EH$ hr ñHy$b",
                    "source_location": {"pdf_page": 3, "column": "left", "top_y": 142.32},
                },
            }],
        }
        import_tre4_course.validate_tre_hindi_ocr_preflight([tre1, tre3])

        bad = {
            "cycle": "TRE 1.0",
            "question_snapshots": [{
                "source_question_number": 1,
                "prompt_i18n": {"hi": "VrZ AßH$moß H$s {H$VZr"},
            }],
        }
        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "Refusing database writes"):
            import_tre4_course.validate_tre_hindi_ocr_preflight([bad, tre3])

    def test_ocr_reconstructed_hindi_prompt_keeps_raw_provenance_and_review_pending(self):
        record = {
            "source_question_number": 1,
            "section_code": "GENERAL_STUDIES",
            "source_variants": {
                "en": {
                    "prompt_raw": "How many three-digit numbers are divisible by 5?",
                    "prompt_i18n": "How many three-digit numbers are divisible by 5?",
                    "options": [{"key": "A", "raw_text": "180", "text_i18n": "180", "content_kind": "PROSE"}],
                },
                "hi": {
                    "prompt_raw": "VrZ AßH$moß H$s {H$VZr",
                    "prompt_ocr_text": "तीन अंकों की कितनी संख्याएँ 5 से विभाज्य हैं?",
                    "prompt_ocr_status": "OCR_SHREEDEV_RECONSTRUCTED_REQUIRES_HUMAN_REVIEW",
                    "prompt_i18n": "तीन अंकों की कितनी संख्याएँ 5 से विभाज्य हैं?",
                    "options": [{
                        "key": "A", "raw_text": "एक सौ अस्सी legacy", "text_i18n": "एक सौ अस्सी",
                        "ocr_text_i18n": "एक सौ अस्सी",
                        "ocr_status": "OCR_SHREEDEV_OPTION_RECONSTRUCTED_REQUIRES_HUMAN_REVIEW",
                        "hindi_ocr_status": "OCR_SHREEDEV_OPTION_RECONSTRUCTED_REQUIRES_HUMAN_REVIEW",
                        "content_kind": "PROSE"
                    }],
                },
            },
            "source_locations": {"hi": {"pdf_page": 3, "column": "left", "top_y": 155.74}},
            "review_flags": ["HINDI_FONT_DETECTION_UNCERTAIN"],
        }

        snapshot = import_tre4_course.build_question_snapshot(
            record, "TRE 1.0", "data/TRE-Papres/sources/tre1.pdf", "a" * 64
        )

        self.assertEqual(snapshot["prompt_i18n"]["hi"], "तीन अंकों की कितनी संख्याएँ 5 से विभाज्य हैं?")
        self.assertEqual(snapshot["hindi_prompt_reconstruction"]["method"], "TESSERACT_HINDI_OCR")
        self.assertEqual(snapshot["hindi_prompt_reconstruction"]["status"], "REQUIRES_HUMAN_REVIEW")
        self.assertEqual(snapshot["hindi_prompt_reconstruction"]["raw_legacy_text"], "VrZ AßH$moß H$s {H$VZr")
        self.assertEqual(snapshot["hindi_prompt_reconstruction"]["source_location"]["pdf_page"], 3)
        record["stimulus_i18n"] = {"hi": "रतन और अजय एक ही स्कूल के छात्र थे। रतन गरीब था और अजय धनी।"}
        record["hindi_stimulus_reconstruction"] = {
            "method": "TESSERACT_HINDI_OCR",
            "status": "REQUIRES_HUMAN_REVIEW",
            "raw_legacy_text": "aVZ Am¡a AO¶ EH$ hr ñHy$b",
            "source_location": {"pdf_page": 4, "column": "right", "top_y": 210.5},
        }
        snapshot = import_tre4_course.build_question_snapshot(
            record, "TRE 1.0", "data/TRE-Papres/sources/tre1.pdf", "a" * 64
        )
        self.assertEqual(snapshot["hindi_stimulus_reconstruction"]["source_location"]["pdf_page"], 4)
        self.assertEqual(snapshot["options"][0]["text_i18n"]["hi"], "एक सौ अस्सी")
        self.assertEqual(snapshot["options"][0]["hindi_ocr_reconstruction"]["status"], "REQUIRES_HUMAN_REVIEW")
        self.assertEqual(snapshot["options"][0]["hindi_ocr_reconstruction"]["raw_legacy_text"], "एक सौ अस्सी legacy")
        self.assertEqual(snapshot["question_review_status"], "PENDING_HUMAN_REVIEW")
        self.assertEqual(snapshot["answer_review_status"], "PENDING_HUMAN_REVIEW")
        self.assertEqual(snapshot["answer_payload"], {"kind": "UNRESOLVED", "value": None})

    def test_status_vocabulary_matches_schema_and_supported_workflows(self):
        root = SCRIPT.parents[1]
        releases_and_offers = (root / "services/api/src/main/resources/db/migration/V125__institution_course_releases_and_tenant_offers.sql").read_text(encoding="utf-8")
        packs = (root / "services/api/src/main/resources/db/migration/V177__course_type_registry_and_assessment_packs.sql").read_text(encoding="utf-8")
        assessment_controller = (root / "services/api/src/main/java/com/quantaedge/api/AssessmentController.java").read_text(encoding="utf-8")
        hrms_controller = (root / "services/api/src/main/java/com/quantaedge/api/PlatformInstitutionController.java").read_text(encoding="utf-8")
        offer_controller = (root / "services/api/src/main/java/com/quantaedge/api/CourseMarketplaceLaunchController.java").read_text(encoding="utf-8")

        self.assertIn("'DRAFT','IN_QUALITY_REVIEW','QUALITY_APPROVED','SHAREABLE'", releases_and_offers)
        self.assertIn("'LEGACY_MIGRATED','WITHDRAWN','REJECTED'", releases_and_offers)
        self.assertIn("status IN ('DRAFT','PUBLISHED','ARCHIVED')", packs)
        self.assertIn('Set.of("DRAFT", "PUBLISHED", "ARCHIVED")', assessment_controller)
        self.assertIn('Set.of("APPROVED","REJECTED","PENDING_HUMAN_REVIEW")', assessment_controller)
        self.assertIn('snapshot.put("answer_review_status",reviewStatus)', assessment_controller)
        self.assertIn('String next=approved?"QUALITY_APPROVED":"REJECTED"', hrms_controller)
        self.assertIn("status IN ('DRAFT','IN_REVIEW','APPROVED','PUBLISHED','REJECTED','ARCHIVED')", releases_and_offers)
        self.assertIn('next="IN_REVIEW"', offer_controller)
        typed_readiness_v204 = (root / "services/api/src/main/resources/db/migration/V204__typed_assessment_answer_review_readiness.sql").read_text(encoding="utf-8")
        marketplace_readiness_v205 = (root / "services/api/src/main/resources/db/migration/V205__active_course_type_marketplace_readiness.sql").read_text(encoding="utf-8")
        importer = SCRIPT.read_text(encoding="utf-8")
        self.assertIn("assessment_question_snapshot_publish_ready(aq.question_snapshot)", typed_readiness_v204)
        self.assertIn("registered_type.status='ACTIVE'", marketplace_readiness_v205)
        self.assertIn("identity.status='ACTIVE'", marketplace_readiness_v205)
        self.assertIn("conflicting_release.source_institution_id<>identity.source_institution_id", marketplace_readiness_v205)
        self.assertIn("hrms_published_by_staff_id IS NOT NULL", importer)
        self.assertNotIn("published_by_admin_id IS NOT NULL", importer)
        self.assertIn("Flyway V205 is required", importer)
        self.assertIn("Flyway V204 is required: the shared typed assessment", importer)
        self.assertNotIn('next="SUBMITTED"', offer_controller)


    def test_tre_release_requires_the_v220_bilingual_explanation_gate(self):
        migration = SCRIPT.parents[1] / "services/api/src/main/resources/db/migration/V220__tre_pyq_bilingual_explanation_publication_gate.sql"
        sql = migration.read_text(encoding="utf-8")
        importer = SCRIPT.read_text(encoding="utf-8")

        self.assertIn("BILINGUAL_SOURCE_VARIANTS", sql)
        self.assertIn("explanation_i18n", sql)
        self.assertIn("TRE 1.0", sql)
        self.assertIn("TRE 3.0", sql)
        self.assertIn("Flyway V220 is required", importer)
        self.assertIn('"explanation_i18n" not in answer_gate_definition', importer)

    def test_final_answer_key_registry_covers_every_booklet_question_and_series(self):
        registry = import_tre4_course.load_answer_key_registry()
        import_tre4_course.validate_answer_key_registry(registry)
        by_cycle = {row["cycle"]: row for row in registry["cycles"]}

        expected = {
            "TRE 1.0": (120, "A", {"84"}),
            "TRE 2.0": (150, "A", {"104"}),
            "TRE 3.0": (150, "E", {"52", "69"}),
        }
        for cycle, (count, series, deleted) in expected.items():
            with self.subTest(cycle=cycle):
                row = by_cycle[cycle]
                self.assertEqual(row["booklet_series"], series)
                self.assertEqual(len(row["answers"]), count)
                self.assertEqual(row["adopted_as_final"], True)
                self.assertIn("FINAL", row["answer_key_document_status"].upper())
                self.assertEqual(
                    {number for number, value in row["answers"].items() if value == "DELETED"},
                    deleted,
                )
                self.assertTrue(row["answer_key_source_url"].startswith("https://"))

        self.assertEqual(by_cycle["TRE 2.0"]["answers"]["76"], "D")
        self.assertEqual(by_cycle["TRE 2.0"]["answers"]["94"], "D")
        self.assertEqual(by_cycle["TRE 2.0"]["answers"]["99"], "D")
        self.assertEqual(by_cycle["TRE 2.0"]["answers"]["118"], "D")
        self.assertEqual(by_cycle["TRE 3.0"]["answers"]["E-4"], "D")
        self.assertEqual(by_cycle["TRE 3.0"]["answers"]["H-9"], "C")
        self.assertEqual(by_cycle["TRE 3.0"]["answers"]["71"], "D")
        self.assertEqual(by_cycle["TRE 3.0"]["answers"]["91"], "E")

    def test_all_adopted_final_key_values_match_the_final_series_tables(self):
        registry = import_tre4_course.load_answer_key_registry()
        papers = {paper["cycle"]: paper["answers"] for paper in registry["cycles"]}

        def values(source):
            return source.split()

        # Transcribed from the final Series-A / Set-E tables. These assertions lock all
        # 420 answer identities, including the explicit Deleted entries.
        tre1 = values(
            "A A A A B B C C C B A A A A D B B A C E A A A A C B B A C A "
            "A C A A A C E B A C"
        )
        tre1 += values("C A E D B B A E A C C C D B B A A C C B")
        tre1 += values("A C C B B B D C A A A A B D B B B A E B")
        tre1 += values("C C A DELETED A C C A E B C A D C A B A A C B")
        tre1 += values("B A D A E C A D C C B C D D A A A D A B")
        self.assertEqual(len(tre1), 120)
        self.assertEqual(
            {str(index + 1): answer for index, answer in enumerate(tre1)},
            papers["TRE 1.0"],
        )

        tre2 = values(
            "B B D D A E D D A B C B A A A B C A B C D A E A A E C C B C"
        )
        tre2 += values(
            "C B C B B D A A A C B B C C D A B A C A C C C A A B B B B A"
        )
        tre2 += values(
            "B C C C B C C D B E A B A A A D C A B B C C B C B C C C B A"
        )
        tre2 += values(
            "A A B D B A A B D B B B A DELETED E B C C C B A A A B C C A D B A"
        )
        tre2 += values(
            "A B B B A C A B B B A C B C B A C C C B A B C A A B C A C B"
        )
        self.assertEqual(len(tre2), 150)
        self.assertEqual(
            {str(index + 1): answer for index, answer in enumerate(tre2)},
            papers["TRE 2.0"],
        )

        tre3 = {}
        for index, answer in enumerate(values("D C C D C C C E"), 1):
            tre3[f"E-{index}"] = answer
        for index, answer in enumerate(
            values("C A D B C E A B B C E B D A C B E A C D B A"), 9
        ):
            tre3[f"H-{index}"] = answer
        for index, answer in enumerate(
            values(
                "E B A E C A C B C E E C C C B B D C B A A DELETED B B "
                "A A D B A E C B B B B D A E DELETED C"
            ),
            31,
        ):
            tre3[str(index)] = answer
        for index, answer in enumerate(
            values(
                "D E D C A A A D B B A C D E E D A E C B E B E B E B C C B E "
                "B B D C C A D C D B A B A A A B D A C C A B C C B E B B D "
                "B D C C E B D A C A A E C B A C D A E B C"
            ),
            71,
        ):
            tre3[str(index)] = answer
        self.assertEqual(len(tre3), 150)
        self.assertEqual(tre3, papers["TRE 3.0"])

    def test_tre1_exam_date_matches_the_final_key_and_source_booklet(self):
        source_register = json.loads(
            (SCRIPT.parents[1] / "data/TRE-Papres/source-register.json").read_text(encoding="utf-8")
        )
        tre1 = next(row for row in source_register["sources"] if row["cycle"] == "TRE 1.0")
        extractor = SCRIPT.parents[1] / "scripts/extract_tre_source_questions.py"
        self.assertEqual(tre1["exam_date"], "2023-08-26")
        self.assertIn('"exam_date": "2023-08-26"', extractor.read_text(encoding="utf-8"))
        self.assertNotIn('"exam_date": "2023-08-24"', extractor.read_text(encoding="utf-8"))

    def test_final_answer_key_registry_rejects_a_wrong_booklet_series(self):
        registry = import_tre4_course.load_answer_key_registry()
        altered = json.loads(json.dumps(registry))
        next(row for row in altered["cycles"] if row["cycle"] == "TRE 3.0")["booklet_series"] = "F"
        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "requires 'E'"):
            import_tre4_course.validate_answer_key_registry(altered)

    def test_final_answer_key_registry_rejects_missing_question_and_unknown_value(self):
        registry = import_tre4_course.load_answer_key_registry()
        missing = json.loads(json.dumps(registry))
        next(row for row in missing["cycles"] if row["cycle"] == "TRE 2.0")["answers"].pop("104")
        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "does not cover the exact booklet"):
            import_tre4_course.validate_answer_key_registry(missing)

        invalid = json.loads(json.dumps(registry))
        next(row for row in invalid["cycles"] if row["cycle"] == "TRE 1.0")["answers"]["1"] = "F"
        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "invalid final-key value"):
            import_tre4_course.validate_answer_key_registry(invalid)

    def test_final_answer_key_resolution_uses_exact_source_id_not_array_position(self):
        registry = import_tre4_course.load_answer_key_registry()
        self.assertEqual(
            import_tre4_course.final_answer_key_for(registry, "TRE 1.0", 84, "A")["answer"],
            "DELETED",
        )
        self.assertEqual(
            import_tre4_course.final_answer_key_for(registry, "TRE 2.0", 104, "A")["answer"],
            "DELETED",
        )
        self.assertEqual(
            import_tre4_course.final_answer_key_for(registry, "TRE 3.0", "E-4", "E")["answer"],
            "D",
        )
        self.assertEqual(
            import_tre4_course.final_answer_key_for(registry, "TRE 3.0", "H-9", "E")["answer"],
            "C",
        )
        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "does not match final key series"):
            import_tre4_course.final_answer_key_for(registry, "TRE 3.0", "H-9", "A")
        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "has no final-key entry"):
            import_tre4_course.final_answer_key_for(registry, "TRE 3.0", "H-31", "E")

    def test_final_key_import_stores_E_as_an_authored_option_not_a_mock_skip(self):
        key = {
            "answer": "E",
            "question_number": "17",
            "cycle": "TRE 2.0",
            "booklet_series": "A",
            "document_title": "FINAL ANSWER KEY: Series-A",
            "document_status": "FINAL ANSWER KEY",
            "source_url": "https://example.test/final-key.pdf",
            "adopted_as_final": True,
            "note": "",
        }
        record = {
            "source_question_number": 17,
            "section_code": "COMPUTER_SCIENCE",
            "source_variants": {
                "en": {
                    "prompt_i18n": "Which value is correct?",
                    "options": [
                        {"key": "A", "text_i18n": "First"},
                        {"key": "E", "text_i18n": "None of the above"},
                    ],
                }
            },
        }
        snapshot = import_tre4_course.build_question_snapshot(
            record, "TRE 2.0", "data/TRE-Papres/sources/tre2.pdf", "a" * 64, key
        )
        self.assertEqual(snapshot["answer_payload"], {"kind": "OPTION", "value": "E"})
        self.assertEqual(snapshot["answer_review_status"], "APPROVED")
        self.assertEqual(snapshot["question_review_status"], "PENDING_HUMAN_REVIEW")
        self.assertEqual(snapshot["explanation_review_status"], "PENDING_HUMAN_REVIEW")
        self.assertTrue(next(option for option in snapshot["options"] if option["key"] == "E")["is_correct"])
        self.assertFalse(next(option for option in snapshot["options"] if option["key"] == "A")["is_correct"])
        self.assertEqual(snapshot["answer_key_status"], "FINAL")
        self.assertEqual(snapshot["answer_key_provenance"]["booklet_series"], "A")
        self.assertIn("EXPLANATION_REQUIRED", snapshot["review_flags"])

    def test_final_deleted_question_remains_unresolved_and_never_marks_an_option_correct(self):
        key = {
            "answer": "DELETED",
            "question_number": "104",
            "cycle": "TRE 2.0",
            "booklet_series": "A",
            "document_title": "FINAL ANSWER KEY: Series-A",
            "document_status": "FINAL ANSWER KEY",
            "source_url": "https://example.test/final-key.pdf",
            "adopted_as_final": True,
            "note": "Question is deleted.",
        }
        record = {
            "source_question_number": 104,
            "section_code": "COMPUTER_SCIENCE",
            "source_variants": {
                "en": {
                    "prompt_i18n": "Deleted question prompt.",
                    "options": [
                        {"key": "A", "text_i18n": "First"},
                        {"key": "B", "text_i18n": "Second"},
                    ],
                }
            },
        }
        snapshot = import_tre4_course.build_question_snapshot(
            record, "TRE 2.0", "data/TRE-Papres/sources/tre2.pdf", "b" * 64, key
        )
        self.assertEqual(snapshot["answer_payload"], {"kind": "UNRESOLVED", "value": None})
        self.assertEqual(snapshot["answer_key_status"], "DELETED")
        self.assertEqual(snapshot["answer_review_status"], "PENDING_HUMAN_REVIEW")
        self.assertEqual(snapshot["score_treatment"], "DELETED_QUESTION_POLICY_REVIEW_REQUIRED")
        self.assertTrue(all(option["is_correct"] is False for option in snapshot["options"]))
        self.assertIn("QUESTION_DELETED_IN_FINAL_KEY", snapshot["review_flags"])
        self.assertIn("DELETED_QUESTION_POLICY_REVIEW_REQUIRED", snapshot["review_flags"])

    def test_final_key_import_fails_when_the_key_option_is_absent_from_source_booklet(self):
        key = {
            "answer": "D",
            "question_number": "71",
            "cycle": "TRE 3.0",
            "booklet_series": "E",
            "document_title": "Final Answer Key, Set-E",
            "document_status": "FINAL ANSWER KEY",
            "source_url": "https://example.test/set-e.pdf",
            "adopted_as_final": True,
            "note": "",
        }
        record = {
            "source_question_number": 71,
            "section_code": "COMPUTER_SCIENCE",
            "source_variants": {
                "en": {
                    "prompt_i18n": "Source question with three choices only.",
                    "options": [
                        {"key": "A", "text_i18n": "First"},
                        {"key": "B", "text_i18n": "Second"},
                        {"key": "C", "text_i18n": "Third"},
                    ],
                }
            },
        }
        with self.assertRaisesRegex(import_tre4_course.ImportErrorSafe, "does not exist in the extracted booklet"):
            import_tre4_course.build_question_snapshot(
                record, "TRE 3.0", "data/TRE-Papres/sources/tre3.pdf", "c" * 64, key
            )




if __name__ == "__main__":
    unittest.main()
