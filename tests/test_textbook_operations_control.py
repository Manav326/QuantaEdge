import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts import textbook_operations_control as control


class TextbookOperationsControlTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.repo = Path(self.temp.name)
        (self.repo / "data/textbook-content-pipeline").mkdir(parents=True)

    def tearDown(self):
        self.temp.cleanup()

    def write_state(self, **overrides):
        value = control.default_state()
        value.update(overrides)
        path = self.repo / control.CONTROL_PATH
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(value), encoding="utf-8")
        return value

    def test_new_system_defaults_to_paused_and_manual_start_required(self):
        state = control.local_state(self.repo)
        self.assertEqual("PAUSED", state["status"])
        with self.assertRaisesRegex(control.ControlError, "not RUNNING"):
            with patch.object(control, "remote_state", return_value=state):
                control.guard(self.repo, "layers_1_5")

    def test_start_creates_new_generation_and_keeps_publication_disabled(self):
        with patch.object(control, "save_state", side_effect=lambda *args, **kwargs: args[1]):
            state = control.change_state(
                self.repo, "start", stage="layers_1_5", classes=[6, 7, 8], max_parallel=2
            )
        self.assertEqual("RUNNING", state["status"])
        self.assertEqual("layers_1_5", state["stage"])
        self.assertEqual([6, 7, 8], state["classes"])
        self.assertEqual(1, state["generation"])
        self.assertFalse(state["automatic_launch_enabled"])
        self.assertFalse(state["publication_allowed"])

    def test_full_pipeline_requires_explicit_experimental_model_acknowledgement(self):
        with self.assertRaisesRegex(control.ControlError, "allow_experimental_model"):
            control.change_state(self.repo, "start", stage="all")
        with patch.object(control, "save_state", side_effect=lambda _repo, value, _message, _extra=None: value):
            state = control.change_state(self.repo, "start", stage="all", allow_experimental_model=True)
        self.assertTrue(state["allow_experimental_model"])
        self.assertEqual("qwen3.5:4b", state["generation_model"])
        self.assertEqual(3, state["max_automatic_resume_rounds"])

    def test_class_scoped_layer45_start_is_rejected_because_coordinator_is_class_wide(self):
        with self.assertRaisesRegex(control.ControlError, "class-wide"):
            control.change_state(self.repo, "start", stage="layers_1_5", classes=[6])

    def test_layers_6_to_8_can_be_started_for_one_class_with_explicit_model_consent(self):
        with patch.object(control, "save_state", side_effect=lambda _repo, value, _message, _extra=None: value):
            state = control.change_state(self.repo, "start", stage="layers_6_8", classes=[7], allow_experimental_model=True)
        self.assertEqual([7], state["classes"])
        self.assertTrue(state["allow_experimental_model"])

    def test_resume_is_allowed_only_from_paused_or_stopped(self):
        self.write_state(status="RUNNING")
        with self.assertRaisesRegex(control.ControlError, "current system state is RUNNING"):
            control.change_state(self.repo, "resume")
        self.write_state(status="PAUSED")
        with patch.object(control, "save_state", side_effect=lambda *args, **kwargs: args[1]):
            resumed = control.change_state(self.repo, "resume", stage="layers_6_8", allow_experimental_model=True)
        self.assertEqual("RUNNING", resumed["status"])
        self.assertEqual("layers_6_8", resumed["stage"])

    def test_start_and_resume_refuse_when_pause_or_stop_is_still_requested(self):
        for status in ("PAUSE_REQUESTED", "STOP_REQUESTED"):
            self.write_state(status=status)
            with self.subTest(status=status):
                with self.assertRaises(control.ControlError):
                    control.change_state(self.repo, "start")
                with self.assertRaises(control.ControlError):
                    control.change_state(self.repo, "resume")

    def test_pause_requests_cooperative_yield_instead_of_cancel(self):
        self.write_state(status="RUNNING", stage="all")
        with patch.object(control, "save_state", side_effect=lambda *args, **kwargs: args[1]):
            state = control.change_state(self.repo, "pause", reason="operator pause")
        self.assertEqual("PAUSE_REQUESTED", state["status"])
        self.assertEqual("pause", state["requested_action"])
        self.assertEqual("operator pause", state["reason"])

    def test_stop_all_escalates_a_pause_request(self):
        self.write_state(status="PAUSE_REQUESTED")
        with patch.object(control, "save_state", side_effect=lambda *args, **kwargs: args[1]):
            state = control.change_state(self.repo, "stop_all")
        self.assertEqual("STOP_REQUESTED", state["status"])
        self.assertIsNotNone(state["stop_requested_at"])

    def test_pause_cannot_downgrade_a_stop_request(self):
        self.write_state(status="STOP_REQUESTED")
        with self.assertRaisesRegex(control.ControlError, "cannot downgrade"):
            control.change_state(self.repo, "pause")

    def test_reconcile_only_transitions_requested_pause_or_stop(self):
        self.write_state(status="RUNNING")
        with patch.object(control, "save_state") as save:
            result = control.change_state(self.repo, "reconcile")
        save.assert_not_called()
        self.assertEqual("RUNNING", result["status"])
        for old, expected in (("PAUSE_REQUESTED", "PAUSED"), ("STOP_REQUESTED", "STOPPED")):
            self.write_state(status=old)
            with patch.object(control, "save_state", side_effect=lambda *args, **kwargs: args[1]):
                result = control.change_state(self.repo, "reconcile")
            self.assertEqual(expected, result["status"])

    def test_worker_guard_requires_running_and_matching_stage(self):
        state = self.write_state(status="RUNNING", stage="layers_1_5")
        with patch.object(control, "remote_state", return_value=state):
            self.assertEqual(state, control.guard(self.repo, "layers_1_5"))
            with self.assertRaisesRegex(control.ControlError, "scoped to layers_1_5"):
                control.guard(self.repo, "layers_6_8")

    def test_worker_guard_fails_closed_when_state_branch_cannot_be_read(self):
        with patch.object(control, "remote_state", side_effect=control.ControlError("fetch denied")):
            with self.assertRaisesRegex(control.ControlError, "fetch denied"):
                control.guard(self.repo, "layers_1_5")

    def test_all_stage_authorizes_each_individual_pipeline_stage(self):
        state = self.write_state(status="RUNNING", stage="all")
        with patch.object(control, "remote_state", return_value=state):
            for stage in ("extraction", "layers_1_5", "benchmark", "layers_6_8"):
                with self.subTest(stage=stage):
                    self.assertEqual(state, control.guard(self.repo, stage))

    def test_layers_6_to_8_stage_also_allows_the_benchmark_substage(self):
        state = self.write_state(status="RUNNING", stage="layers_6_8")
        with patch.object(control, "remote_state", return_value=state):
            self.assertEqual(state, control.guard(self.repo, "benchmark"))
            self.assertEqual(state, control.guard(self.repo, "layers_6_8"))

    def test_advance_round_resumes_until_configured_limit_then_pauses(self):
        self.write_state(status="RUNNING", automatic_resume_rounds_completed=0, max_automatic_resume_rounds=2)
        with patch.object(control, "save_state", side_effect=lambda _repo, value, _message, _extra=None: value):
            first = control.change_state(self.repo, "advance_round")
        self.assertEqual(1, first["automatic_resume_rounds_completed"])
        self.assertTrue(first["continue"])
        self.write_state(status="RUNNING", automatic_resume_rounds_completed=1, max_automatic_resume_rounds=2)
        with patch.object(control, "save_state", side_effect=lambda _repo, value, _message, _extra=None: value):
            second = control.change_state(self.repo, "advance_round")
        self.assertEqual("PAUSED", second["status"])
        self.assertFalse(second["continue"])
        self.assertEqual(2, second["automatic_resume_rounds_completed"])

    def test_advance_round_refuses_after_pause_or_stop(self):
        for state in ("PAUSED", "PAUSE_REQUESTED", "STOP_REQUESTED"):
            self.write_state(status=state)
            with self.subTest(state=state):
                with self.assertRaises(control.ControlError):
                    control.change_state(self.repo, "advance_round")

    def test_invalid_publication_or_automatic_launch_flags_are_rejected(self):
        for field, value in (("publication_allowed", True), ("automatic_launch_enabled", True)):
            state = control.default_state()
            state[field] = value
            with self.subTest(field=field):
                with self.assertRaises(control.ControlError):
                    control.validate_state(state)

    def test_invalid_stage_and_resource_budget_are_rejected(self):
        with self.assertRaises(control.ControlError):
            control.change_state(self.repo, "start", stage="unknown")
        with self.assertRaises(control.ControlError):
            control.change_state(self.repo, "start", max_parallel=3)

    def test_classes_are_validated_and_deduplicated(self):
        with patch.object(control, "save_state", side_effect=lambda *args, **kwargs: args[1]):
            state = control.change_state(self.repo, "start", stage="layers_6_8", classes=[8, 6, 8], allow_experimental_model=True)
        self.assertEqual([6, 8], state["classes"])
        with self.assertRaises(control.ControlError):
            control.change_state(self.repo, "start", stage="layers_6_8", classes=[5], allow_experimental_model=True)


    def test_start_persists_exact_source_book_scope_for_resumes(self):
        with patch.object(control, "save_state", side_effect=lambda *args, **kwargs: args[1]):
            state = control.change_state(
                self.repo, "start", stage="layers_6_8", classes=[8],
                allow_experimental_model=True, source_book_id="ncert-c8-hindi-hhgp2",
            )
        self.assertEqual("ncert-c8-hindi-hhgp2", state["source_book_id"])



if __name__ == "__main__":
    unittest.main()
