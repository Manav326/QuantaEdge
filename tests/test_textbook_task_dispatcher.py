import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts import textbook_task_dispatcher as dispatcher


class TextbookTaskDispatcherTests(unittest.TestCase):
    def base(self, **overrides):
        value = {
            "task": "extract_and_mirror",
            "class_no": "all",
            "book_pair_id": "all",
            "analysis_mode": "prepare_only",
            "generation_mode": "run",
            "source_book_id": "all",
            "vision_model": "qwen2.5vl:3b",
            "checkpoint_batch_size": "10",
            "generation_model": "qwen3.5:4b",
            "max_model_calls": 6,
            "checkpoint_every": 2,
            "max_parallel": 2,
            "confirm_expensive_processing": True,
            "allow_experimental_model": False,
            "cache_language": "both",
            "cache_class_no": 6,
            "cache_download_artifacts": False,
            "cache_book_code": "",
            "cache_max_books": 0,
            "cache_refresh": False,
            "cache_download_workers": 2,
            "cache_push_batch_size": 2,
            "cache_retry_rounds": 3,
        }
        value.update(overrides)
        return value

    def test_progress_report_is_default_read_only_task_and_needs_no_confirmation(self):
        plan = dispatcher.build_task_plan(self.base(task="progress_report", confirm_expensive_processing=False))
        self.assertEqual("textbook-progress-report.yml", plan["workflow"])
        self.assertIsNone(plan["stage"])
        self.assertEqual({}, plan["inputs"])

    def test_expensive_task_requires_explicit_operator_acknowledgement(self):
        with self.assertRaisesRegex(ValueError, "confirm_expensive_processing=true"):
            dispatcher.build_task_plan(self.base(confirm_expensive_processing=False))

    def test_cache_refresh_and_queue_repair_share_cache_workflow_with_different_refresh_flags(self):
        refresh = dispatcher.build_task_plan(self.base(task="refresh_source_cache", cache_class_no=6))
        repair = dispatcher.build_task_plan(self.base(task="repair_source_cache_queue", cache_class_no=6))
        self.assertEqual("textbook-cache.yml", refresh["workflow"])
        self.assertTrue(refresh["inputs"]["refresh"])
        self.assertFalse(repair["inputs"]["refresh"])
        self.assertFalse(refresh["inputs"]["repair_queue"])
        self.assertTrue(repair["inputs"]["repair_queue"])
        self.assertEqual("cache", refresh["stage"])
        self.assertEqual("cache", repair["stage"])

    def test_unified_cache_task_requires_one_class_and_persists_that_exact_scope(self):
        plan = dispatcher.build_task_plan(self.base(
            task="refresh_source_cache",
            class_no="all",
            cache_class_no=7,
        ))
        self.assertEqual([7], plan["classes"])
        self.assertEqual(7, plan["inputs"]["class_no"])
        with self.assertRaisesRegex(ValueError, "does not match selected class scope"):
            dispatcher.build_task_plan(self.base(
                task="refresh_source_cache",
                class_no="8",
                cache_class_no=7,
            ))
        with self.assertRaisesRegex(ValueError, "one of Classes 6, 7 or 8"):
            dispatcher.build_task_plan(self.base(
                task="refresh_source_cache",
                class_no="all",
                cache_class_no=0,
            ))

    def test_cache_class_and_resource_budgets_are_validated(self):
        for invalid_class in (0, 5):
            with self.subTest(cache_class_no=invalid_class), self.assertRaisesRegex(ValueError, "cache_class_no"):
                dispatcher.build_task_plan(self.base(task="refresh_source_cache", cache_class_no=invalid_class))
        with self.assertRaisesRegex(ValueError, "download_workers"):
            dispatcher.build_task_plan(self.base(task="refresh_source_cache", cache_download_workers=9))

    def test_cache_start_persists_the_actual_download_worker_budget(self):
        values = self.base(
            task="refresh_source_cache",
            class_no="all",
            cache_class_no=8,
            cache_download_workers=7,
        )
        with tempfile.TemporaryDirectory() as temp:
            with patch.object(dispatcher, "change_state", return_value={"status": "RUNNING"}) as change, patch.object(
                dispatcher, "dispatch_workflow"
            ):
                dispatcher.start_and_dispatch(
                    Path(temp), "Manav326/QuantaEdge", "token", values
                )
        self.assertEqual([8], change.call_args.kwargs["classes"])
        self.assertEqual(7, change.call_args.kwargs["max_parallel"])

    def test_extract_task_uses_manual_class_scope_and_global_extraction_stage(self):
        plan = dispatcher.build_task_plan(self.base(task="extract_and_mirror", class_no="7"))
        self.assertEqual("textbook-extraction-pilot.yml", plan["workflow"])
        self.assertEqual({"class_no": "7"}, plan["inputs"])
        self.assertEqual("extraction", plan["stage"])
        self.assertEqual([7], plan["classes"])

    def test_exact_pair_prepare_only_is_source_scoped(self):
        plan = dispatcher.build_task_plan(self.base(
            task="prepare_layers_1_5",
            class_no="all",
            book_pair_id="class7-science-bilingual",
            analysis_mode="prepare_only",
        ))
        self.assertEqual("textbook-visual-candidates-v3.yml", plan["workflow"])
        self.assertEqual("class7-science-bilingual", plan["inputs"]["book_pair_id"])
        self.assertEqual("prepare_only", plan["inputs"]["analysis_mode"])
        self.assertEqual("layers_1_5", plan["stage"])

    def test_analyze_all_requires_the_entire_coordinated_class_matrix(self):
        with self.assertRaisesRegex(ValueError, "class-wide"):
            dispatcher.build_task_plan(self.base(
                task="prepare_layers_1_5",
                class_no="7",
                analysis_mode="analyze_all",
            ))
        with self.assertRaisesRegex(ValueError, "class-wide"):
            dispatcher.build_task_plan(self.base(
                task="prepare_layers_1_5",
                book_pair_id="class7-science-bilingual",
                analysis_mode="analyze_all",
            ))

    def test_layer45_repair_is_always_full_class_and_pair_scope(self):
        plan = dispatcher.build_task_plan(self.base(task="repair_layers_4_5"))
        self.assertEqual("resume_layers_4_5", plan["inputs"]["analysis_mode"])
        with self.assertRaisesRegex(ValueError, "class-wide"):
            dispatcher.build_task_plan(self.base(task="repair_layers_4_5", class_no="6"))

    def test_manual_correction_rebuild_accepts_one_exact_pair_without_model_calls(self):
        plan = dispatcher.build_task_plan(self.base(
            task="rebuild_corrections",
            class_no="7",
            book_pair_id="class7-maths-part1-bilingual",
        ))
        self.assertEqual("rebuild_corrections", plan["inputs"]["operation"])
        self.assertEqual("class7-maths-part1-bilingual", plan["inputs"]["book_pair_id"])
        self.assertEqual("layers_1_5", plan["stage"])

    def test_layers68_requires_experimental_consent_and_source_identity(self):
        with self.assertRaisesRegex(ValueError, "allow_experimental_model=true"):
            dispatcher.build_task_plan(self.base(task="layers_6_8"))
        plan = dispatcher.build_task_plan(self.base(
            task="layers_6_8",
            class_no="8",
            source_book_id="ncert-c8-hindi-hhgp2",
            allow_experimental_model=True,
        ))
        self.assertEqual("textbook-layers-6-8-matrix.yml", plan["workflow"])
        self.assertEqual("ncert-c8-hindi-hhgp2", plan["inputs"]["source_book_id"])
        self.assertEqual("layers_6_8", plan["stage"])
        self.assertEqual([8], plan["classes"])
        with self.assertRaisesRegex(ValueError, "not part of the selected class scope"):
            dispatcher.build_task_plan(self.base(
                task="layers_6_8",
                class_no="7",
                source_book_id="ncert-c8-hindi-hhgp2",
                allow_experimental_model=True,
            ))

    def test_start_and_dispatch_persists_audited_task_before_dispatch(self):
        values = self.base(task="extract_and_mirror")
        with tempfile.TemporaryDirectory() as temp:
            with patch.object(dispatcher, "change_state", return_value={"status": "RUNNING"}) as change, \
                 patch.object(dispatcher, "dispatch_workflow") as dispatch:
                result = dispatcher.start_and_dispatch(
                    Path(temp), "Manav326/QuantaEdge", "token", values
                )
        self.assertEqual("DISPATCHED", result["action"])
        self.assertEqual("extract_and_mirror", result["task"])
        self.assertEqual("extraction", change.call_args.kwargs["stage"])
        self.assertEqual("extract_and_mirror", change.call_args.kwargs["task"])
        self.assertEqual("all", change.call_args.kwargs["source_book_id"])
        self.assertEqual(2, change.call_args.kwargs["max_parallel"])
        dispatch.assert_called_once_with(
            "Manav326/QuantaEdge", "textbook-extraction-pilot.yml", {"class_no": "all"}, "token"
        )


    def test_layers68_start_persists_exact_selected_source_book_for_resume(self):
        values = self.base(
            task="layers_6_8",
            class_no="8",
            source_book_id="ncert-c8-hindi-hhgp2",
            allow_experimental_model=True,
        )
        with tempfile.TemporaryDirectory() as temp:
            with patch.object(dispatcher, "change_state", return_value={"status":"RUNNING"}) as change, patch.object(
                dispatcher, "dispatch_workflow"
            ):
                dispatcher.start_and_dispatch(
                    Path(temp), "Manav326/QuantaEdge", "token", values
                )
        self.assertEqual("ncert-c8-hindi-hhgp2", change.call_args.kwargs["source_book_id"])

    def test_dispatch_failure_marks_the_global_task_failed(self):
        values = self.base(task="extract_and_mirror")
        with tempfile.TemporaryDirectory() as temp:
            with patch.object(dispatcher, "change_state", return_value={"status": "RUNNING"}) as change, \
                 patch.object(dispatcher, "dispatch_workflow", side_effect=RuntimeError("HTTP 403")):
                with self.assertRaisesRegex(RuntimeError, "HTTP 403"):
                    dispatcher.start_and_dispatch(Path(temp), "Manav326/QuantaEdge", "token", values)
        self.assertEqual("fail", change.call_args_list[-1].args[1])

    def test_unknown_task_and_worker_budget_are_rejected(self):
        with self.assertRaisesRegex(ValueError, "Unsupported textbook task"):
            dispatcher.build_task_plan(self.base(task="invented_task"))
        with self.assertRaisesRegex(ValueError, "max_parallel"):
            dispatcher.build_task_plan(self.base(max_parallel=3))


if __name__ == "__main__":
    unittest.main()
