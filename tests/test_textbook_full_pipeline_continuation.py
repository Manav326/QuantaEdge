import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts import textbook_full_pipeline_continuation as continuation
from scripts.textbook_operations_control import CONTROL_PATH


class TextbookFullPipelineContinuationTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.repo = Path(self.temp.name)
        self.state = {
            "schema_version": "quantaedge.textbook-operations-control.v1",
            "status": "RUNNING",
            "stage": "all",
            "classes": [6, 7, 8],
            "generation": 1,
            "max_parallel": 2,
            "generation_model": "qwen3.5:4b",
            "vision_model": "qwen2.5vl:3b",
            "max_model_calls": 6,
            "checkpoint_every": 2,
            "checkpoint_batch_size": "10",
            "allow_experimental_model": True,
            "automatic_resume_rounds_completed": 0,
            "max_automatic_resume_rounds": 3,
            "publication_allowed": False,
            "automatic_launch_enabled": False,
            "task": "",
            "source_book_id": "all",
        }
        path = self.repo / CONTROL_PATH
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(self.state), encoding="utf-8")
        layer45 = self.repo / "data/textbook-content-pipeline/resume-control.v1.json"
        layer45.parent.mkdir(parents=True, exist_ok=True)
        layer45.write_text(json.dumps({
            "schema_version": "quantaedge.textbook-layer45-resume-control.v1",
            "active": False,
            "status": "COMPLETE",
        }), encoding="utf-8")

    def tearDown(self):
        self.temp.cleanup()

    def run_event(self, workflow, *, dispatch=None, conclusion="success", state=None, layer45=None, reconcile=None):
        active_state = state or self.state
        def control_action(_repo, action_name, _reason=""):
            if action_name == "advance_round":
                return {**active_state, "status": "RUNNING", "continue": True}
            return {**active_state, "status": "COMPLETE"}
        with patch.object(continuation, "read_control", return_value=state or self.state), \
             patch.object(continuation, "read_layer45_control", return_value=layer45 or {
                 "schema_version": "quantaedge.textbook-layer45-resume-control.v1",
                 "active": False,
                 "status": "COMPLETE",
             }), \
             patch.object(continuation, "run_control_action", side_effect=control_action) as action:
            result = continuation.process_event(
                self.repo,
                repository="Manav326/QuantaEdge",
                workflow_name=workflow,
                conclusion=conclusion,
                token="test-token",
                dispatch=dispatch,
                reconcile_generation=reconcile,
            )
        return result, action

    def test_extraction_mirror_dispatches_layer45_when_global_stage_is_all(self):
        dispatched = []
        def fake_dispatch(repository, workflow, inputs, token):
            dispatched.append((repository, workflow, inputs, token))
        result, _ = self.run_event(continuation.MIRROR_WORKFLOW, dispatch=fake_dispatch)
        self.assertEqual("DISPATCH_LAYERS_1_5", result["action"])
        self.assertEqual("textbook-visual-candidates-v3.yml", dispatched[0][1])
        self.assertEqual("analyze_all", dispatched[0][2]["analysis_mode"])

    def test_extraction_mirror_completes_when_extraction_is_the_only_selected_stage(self):
        state = {**self.state, "stage": "extraction"}
        result, action = self.run_event(continuation.MIRROR_WORKFLOW, state=state)
        self.assertEqual("COMPLETE_EXTRACTION", result["action"])
        self.assertEqual("complete", action.call_args.args[1])

    def test_cache_workflow_completes_only_when_cache_is_the_selected_stage(self):
        state = {**self.state, "stage": "cache"}
        result, action = self.run_event(continuation.CACHE_WORKFLOW, state=state)
        self.assertEqual("COMPLETE_SOURCE_CACHE", result["action"])
        self.assertEqual("complete", action.call_args.args[1])

    def test_layer45_coordinator_dispatches_benchmark_first_layers68_matrix_for_all_stage(self):
        dispatched = []
        def fake_dispatch(repository, workflow, inputs, token):
            dispatched.append((repository, workflow, inputs, token))
        result, _ = self.run_event(continuation.COORDINATOR_WORKFLOW, dispatch=fake_dispatch)
        self.assertEqual("DISPATCH_LAYERS_6_8", result["action"])
        self.assertEqual("textbook-layers-6-8-matrix.yml", dispatched[0][1])
        self.assertEqual("run", dispatched[0][2]["mode"])
        self.assertEqual("all", dispatched[0][2]["class_no"])
        self.assertTrue(dispatched[0][2]["allow_experimental_model"])

    def test_layer45_coordinator_completes_without_starting_generation_for_scoped_stage(self):
        state = {**self.state, "stage": "layers_1_5"}
        dispatched = []
        result, action = self.run_event(
            continuation.COORDINATOR_WORKFLOW, state=state,
            dispatch=lambda *args: dispatched.append(args),
        )
        self.assertEqual("COMPLETE_LAYERS_1_5", result["action"])
        self.assertEqual([], dispatched)
        self.assertEqual("complete", action.call_args.args[1])

    def test_layer45_pending_or_active_state_never_starts_layers68(self):
        dispatched = []
        result, _ = self.run_event(
            continuation.COORDINATOR_WORKFLOW,
            layer45={"active": True, "status": "IN_PROGRESS"},
            dispatch=lambda *args: dispatched.append(args),
        )
        self.assertEqual("WAIT_FOR_LAYER45", result["action"])
        self.assertEqual([], dispatched)

    def test_exact_source_book_selection_survives_generation_resume(self):
        state = {**self.state, "stage": "layers_6_8", "classes": [8],
                 "source_book_id": "ncert-c8-hindi-hhgp2"}
        dispatched = []
        reconcile = lambda *args, **kwargs: {"all_terminal": False, "source_books_pending": 1}
        result, action = self.run_event(
            continuation.GENERATION_WORKFLOW,
            state=state,
            dispatch=lambda *args: dispatched.append(args),
            reconcile=reconcile,
        )
        self.assertEqual("DISPATCH_LAYERS_6_8_RESUME", result["action"])
        self.assertEqual("resume", dispatched[0][2]["mode"])
        self.assertEqual("ncert-c8-hindi-hhgp2", dispatched[0][2]["source_book_id"])
        self.assertEqual("advance_round", action.call_args.args[1])

    def test_skipped_optional_workflow_does_not_fail_a_running_pipeline(self):
        result, action = self.run_event(
            continuation.MIRROR_WORKFLOW, conclusion="skipped"
        )
        self.assertEqual("NOOP_SKIPPED_SOURCE", result["action"])
        action.assert_not_called()

    def test_skipped_optional_workflow_is_ignored_before_reading_control_state(self):
        with patch.object(continuation, "read_control") as read_state:
            result = continuation.process_event(
                self.repo,
                repository="Manav326/QuantaEdge",
                workflow_name=continuation.MIRROR_WORKFLOW,
                conclusion="skipped",
                token="test-token",
            )
        self.assertEqual("NOOP_SKIPPED_SOURCE", result["action"])
        read_state.assert_not_called()

    def test_failed_workflow_still_marks_the_pipeline_failed(self):
        result, action = self.run_event(
            continuation.MIRROR_WORKFLOW, conclusion="failure"
        )
        self.assertEqual("MARKED_FAILED", result["action"])
        self.assertEqual("fail", action.call_args.args[1])

    def test_non_running_global_state_blocks_every_continuation(self):
        for status in ("PAUSE_REQUESTED", "PAUSED", "STOP_REQUESTED", "STOPPED"):
            with self.subTest(status=status):
                result, _ = self.run_event(
                    continuation.MIRROR_WORKFLOW,
                    state={**self.state, "status": status},
                )
                self.assertEqual("NOOP", result["action"])


if __name__ == "__main__":
    unittest.main()
