import argparse,hashlib,json,tempfile,unittest,subprocess
from pathlib import Path
from unittest.mock import patch
from scripts.quantaedge_textbook_pipeline import backfill_legacy_context_hashes,build_coverage_ledger,changed_correction_paths,git_checkpoint,layer1_inventory_bundle_from_marker,previous_inventory_for_resume,push_oci_artifact_with_retry,rebuild_corrections
def w(p,v):p.write_text(json.dumps(v)+"\n",encoding="utf-8")
class PipelineTests(unittest.TestCase):
 def test_registry_push_retries_transient_network_errors(self):
  failed=subprocess.CompletedProcess(["oras","push"],1,"","Error: Head https://ghcr.io/v2/example/manifests/tag: dial tcp 140.82.112.33:443: i/o timeout")
  succeeded=subprocess.CompletedProcess(["oras","push"],0,"pushed","")
  with patch("scripts.quantaedge_textbook_pipeline.subprocess.run",side_effect=[failed,succeeded]) as run, patch("scripts.quantaedge_textbook_pipeline.time.sleep") as sleep:
   self.assertTrue(push_oci_artifact_with_retry(["oras","push"],cwd=self.root,description="test checkpoint",attempts=3,initial_delay_seconds=1))
  self.assertEqual(2,run.call_count)
  sleep.assert_called_once_with(1)
 def test_registry_push_exhaustion_falls_back_to_git_checkpoint(self):
  failed=subprocess.CompletedProcess(["oras","push"],1,"","Head https://ghcr.io/v2/example/manifests/tag: i/o timeout")
  with patch("scripts.quantaedge_textbook_pipeline.subprocess.run",return_value=failed) as run, patch("scripts.quantaedge_textbook_pipeline.time.sleep") as sleep:
   self.assertFalse(push_oci_artifact_with_retry(["oras","push"],cwd=self.root,description="test checkpoint",attempts=3,initial_delay_seconds=1))
  self.assertEqual(3,run.call_count)
  self.assertEqual([unittest.mock.call(1),unittest.mock.call(2)],sleep.call_args_list)
 def test_registry_push_does_not_retry_permanent_errors(self):
  failed=subprocess.CompletedProcess(["oras","push"],1,"","unauthorized: authentication required")
  with patch("scripts.quantaedge_textbook_pipeline.subprocess.run",return_value=failed) as run, patch("scripts.quantaedge_textbook_pipeline.time.sleep") as sleep:
   with self.assertRaises(subprocess.CalledProcessError):
    push_oci_artifact_with_retry(["oras","push"],cwd=self.root,description="test checkpoint",attempts=4,initial_delay_seconds=1)
  run.assert_called_once()
  sleep.assert_not_called()
 def test_git_checkpoint_delegates_to_isolated_state_helper(self):
  data_path=self.root/"data"/"textbook-content-pipeline"/"class-6"/"books"/"book"/"raw-analysis.json"
  data_path.parent.mkdir(parents=True,exist_ok=True)
  w(data_path,{"checkpoint":1})
  with patch("scripts.quantaedge_textbook_pipeline.subprocess.run") as run:
   git_checkpoint(self.root,[data_path],"checkpoint(content): test")
  command=run.call_args.args[0]
  self.assertTrue(command[1].endswith("persist_textbook_pipeline_state.py"))
  self.assertEqual("commit",command[2])
  self.assertIn("--paths",command)
  self.assertEqual("data/textbook-content-pipeline/class-6/books/book/raw-analysis.json",command[-1])
  self.assertTrue(run.call_args.kwargs["check"])

 def test_git_checkpoint_rejects_application_or_unapproved_paths_before_delegating(self):
  with patch("scripts.quantaedge_textbook_pipeline.subprocess.run") as run:
   with self.assertRaisesRegex(ValueError,"under data/"):
    git_checkpoint(self.root,[self.root/"scripts"/"unsafe.py"],"must reject")
  run.assert_not_called()

 def test_manual_correction_rebuild_enumerates_only_selected_bilingual_pair(self):
  from unittest.mock import call
  selected_pair="class6-science-bilingual"
  other_pair="class6-maths-bilingual"
  selected_slugs=("class6-en-science-9c1315ba","class6-hi-science-f538ae2b")
  other_slugs=("class6-en-maths-bde5606e","class6-hi-maths-0bbba43f")
  paths=[]
  for slug in selected_slugs+other_slugs:
   overlay=self.root/"data"/"textbook-content-pipeline"/"class-6"/"books"/slug/"visual-analysis-corrections.v1.json"
   overlay.parent.mkdir(parents=True,exist_ok=True)
   w(overlay,{"schema_version":"quantaedge.visual-analysis-corrections.v1","corrections":[]})
   ledger=overlay.parent/"coverage-ledger.v1.json"
   w(ledger,{"source_paths":{"inventory":"i.json","raw_analysis":"r.json","manifest":"m.json","text_jsonl":"p.jsonl","effective_analysis_output":"eff.json","coverage_ledger_output":"ledger.json"}})
   paths.append(overlay)
  args=argparse.Namespace(repo_root=self.root,event=None,class_no="6",book_pair_id=selected_pair)
  with patch("scripts.quantaedge_textbook_pipeline.build_coverage_ledger",return_value={"ledger_status":"COMPLETE","summary":{"corrections_applied":1}}) as build:
   self.assertEqual(0,rebuild_corrections(args))
  self.assertEqual(2,build.call_count)
  self.assertEqual({str(path.resolve()) for path in paths[:2]},{str(call.kwargs["corrections_path"].resolve()) for call in build.call_args_list})

 def test_manual_correction_rebuild_without_overlays_is_a_safe_noop(self):
  args=argparse.Namespace(repo_root=self.root,event=None,class_no="all",book_pair_id="all")
  with patch("scripts.quantaedge_textbook_pipeline.build_coverage_ledger") as build:
   self.assertEqual(0,rebuild_corrections(args))
  build.assert_not_called()
 def setUp(self):
  self.tmp=tempfile.TemporaryDirectory();self.addCleanup(self.tmp.cleanup);self.root=Path(self.tmp.name);self.sha="a"*64;self.ash=hashlib.sha256(b"x").hexdigest()
  self.inv=self.root/"i.json";self.raw=self.root/"r.json";self.man=self.root/"m.json";self.txt=self.root/"p.jsonl";self.eff=self.root/"eff.json";self.ledger=self.root/"ledger.json"
  w(self.inv,{"schema_version":"quantaedge.visual-inventory.v1","source":{"book_id":"b","pdf_sha256":self.sha,"pdf_page_count":1,"class":"6"},"pages":[{"source_pdf_page_number":1}],"assets":[{"asset_id":"a1","kind":"page_preview","source_pdf_page_number":1,"asset_sha256":self.ash,"page_text_context":""}]})
  w(self.man,{"book_id":"b","original_book_sha256":self.sha});self.txt.write_text(json.dumps({"source_book_page_number":1,"text":"Water","review_status":"TEXT_EXTRACTED"})+"\n")
  self.analysis={"visual_summary":"Water diagram","visual_type":"diagram","visible_text":[],"concepts":["water"],"context_relation":"near text","limitations":[]}
  w(self.raw,{"schema_version":"quantaedge.visual-analysis.v1","source_book_id":"b","source_pdf_sha256":self.sha,"model":"vision","prompt_version":"p1","results":[{"asset_id":"a1","asset_sha256":self.ash,"source_book_id":"b","source_pdf_sha256":self.sha,"model":"vision","prompt_version":"p1","page_text_context_sha256":hashlib.sha256(b"").hexdigest(),"analysis_status":"DRAFT_REQUIRES_REVIEW","analysis":self.analysis}]})
 def build(self,c=None):return build_coverage_ledger(self.inv,self.raw,self.man,self.txt,self.eff,self.ledger,corrections_path=c,repo_root=self.root)
 def test_complete_inventory(self):
  r=self.build();self.assertEqual("COMPLETE",r["ledger_status"]);self.assertEqual(1,len(r["pages"]));self.assertEqual(1,len(r["visuals"]))
 def test_missing_analysis_is_not_dropped(self):
  r=json.loads(self.raw.read_text());r["results"]=[];w(self.raw,r);out=self.build();self.assertEqual("INCOMPLETE",out["ledger_status"]);self.assertEqual("ANALYSIS_MISSING",out["visuals"][0]["analysis_status"])
 def test_correction_changes_effective_not_raw(self):
  before=self.raw.read_bytes();p=self.root/"c.json";w(p,{"schema_version":"quantaedge.visual-analysis-corrections.v1","source_pdf_sha256":self.sha,"corrections":[{"asset_id":"a1","asset_sha256":self.ash,"status":"ACCEPTED","reviewer":"editor","reason":"correct","analysis_patch":{"visual_summary":"Corrected"}}]})
  out=self.build(p);e=json.loads(self.eff.read_text());self.assertEqual("Corrected",e["results"][0]["effective_analysis"]["visual_summary"]);self.assertEqual(before,self.raw.read_bytes());self.assertEqual(1,out["summary"]["corrections_applied"])
 def test_bad_hash_overlay_rejected(self):
  p=self.root/"c.json";w(p,{"schema_version":"quantaedge.visual-analysis-corrections.v1","source_pdf_sha256":"b"*64,"corrections":[]})
  with self.assertRaisesRegex(ValueError,"hash mismatch"):self.build(p)
 def test_stale_context_checkpoint_is_not_ledger_complete(self):
  inv=json.loads(self.inv.read_text(encoding="utf-8"));inv["assets"][0]["page_text_context"]="Changed extraction context";w(self.inv,inv)
  out=self.build()
  self.assertEqual("INCOMPLETE",out["ledger_status"])
  self.assertEqual("ANALYSIS_STALE_CONTEXT",out["visuals"][0]["analysis_status"])
  self.assertEqual(1,out["summary"]["failed_visual_analyses"])
 def test_backfills_legacy_checkpoint_context_hash_from_matching_inventory(self):
  inv=json.loads(self.inv.read_text(encoding="utf-8"));inv["assets"][0]["page_text_context"]="Water context";w(self.inv,inv)
  raw=json.loads(self.raw.read_text(encoding="utf-8"));raw["results"][0].pop("page_text_context_sha256");w(self.raw,raw)
  updated=backfill_legacy_context_hashes(inv,self.raw,book_id="b",source_sha=self.sha,model="vision")
  self.assertEqual(1,updated)
  result=json.loads(self.raw.read_text(encoding="utf-8"))["results"][0]
  self.assertEqual(hashlib.sha256(b"Water context").hexdigest(),result["page_text_context_sha256"])
 def test_does_not_backfill_legacy_checkpoint_from_wrong_inventory(self):
  inv=json.loads(self.inv.read_text(encoding="utf-8"));inv["source"]["book_id"]="other"
  raw=json.loads(self.raw.read_text(encoding="utf-8"));raw["results"][0].pop("page_text_context_sha256");w(self.raw,raw)
  before=self.raw.read_bytes()
  updated=backfill_legacy_context_hashes(inv,self.raw,book_id="b",source_sha=self.sha,model="vision")
  self.assertEqual(0,updated);self.assertEqual(before,self.raw.read_bytes())
 def test_resume_uses_restored_inventory_only_when_bound_to_prior_checkpoint(self):
  repo_inventory=self.root/"git-inventory.json"
  restore_inventory=self.inv
  marker_path=self.root/"restored-from-ghcr.json"
  package="ghcr.io/example/quantaedge-textbook-visuals"
  source={"book_id":"b","sha256":self.sha}
  prior_index={"source_book_id":"b","source_pdf_sha256":self.sha,
   "inventory_bundle":{"package":package,"tag":"layer1-bundle-1","tar_sha256":"c"*64}}
  w(marker_path,{"source_pdf_sha256":self.sha,"tag":"layer1-bundle-1","tar_sha256":"c"*64})
  prior=previous_inventory_for_resume(repo_inventory,restore_inventory,marker_path,prior_index,source,package)
  self.assertEqual("b",prior["source"]["book_id"])
  self.assertEqual(self.sha,prior["source"]["pdf_sha256"])
 def test_resume_refuses_unbound_restored_inventory_for_legacy_hash_backfill(self):
  repo_inventory=self.root/"git-inventory.json"
  marker_path=self.root/"restored-from-ghcr.json"
  package="ghcr.io/example/quantaedge-textbook-visuals"
  source={"book_id":"b","sha256":self.sha}
  prior_index={"source_book_id":"other","source_pdf_sha256":self.sha,
   "inventory_bundle":{"package":package,"tag":"layer1-bundle-1","tar_sha256":"c"*64}}
  w(marker_path,{"source_pdf_sha256":self.sha,"tag":"layer1-bundle-1","tar_sha256":"c"*64})
  with self.assertRaisesRegex(ValueError,"no matching prior pipeline index"):
   previous_inventory_for_resume(repo_inventory,self.inv,marker_path,prior_index,source,package)
 def test_resume_without_git_inventory_or_verified_restore_marker_does_not_backfill(self):
  repo_inventory=self.root/"git-inventory.json"
  marker_path=self.root/"missing-marker.json"
  source={"book_id":"b","sha256":self.sha}
  prior=previous_inventory_for_resume(repo_inventory,self.inv,marker_path,{},source,"ghcr.io/example/quantaedge-textbook-visuals")
  self.assertIsNone(prior)

 def test_layer1_preparation_marker_reuses_only_matching_inventory_bytes(self):
  inv=self.root/"inventory.json";inv.write_text('{"layer":1}',encoding="utf-8")
  marker=self.root/"marker.json";digest=hashlib.sha256(inv.read_bytes()).hexdigest()
  package="ghcr.io/example/quantaedge-textbook-visuals"
  w(marker,{"schema_version":"quantaedge.visual-inventory-checkpoint-marker.v1","source_book_id":"b","source_pdf_sha256":self.sha,"package":package,"artifact_type":"application/vnd.quantaedge.textbook.visual-inventory-bundle.v1","version_tag":"layer1-checkpoint","bundle_tar_sha256":"c"*64,"preparation_fingerprint":"d"*64,"inventory_json_sha256":digest})
  source={"book_id":"b","sha256":self.sha}
  bundle=layer1_inventory_bundle_from_marker(marker,inv,source,package)
  self.assertEqual("layer1-checkpoint",bundle["tag"])
  inv.write_text('{"layer":2}',encoding="utf-8")
  with self.assertRaisesRegex(ValueError,"marker/source/inventory mismatch"):layer1_inventory_bundle_from_marker(marker,inv,source,package)
 def test_changed_overlay_paths_detected(self):
  ev=self.root/"event.json";w(ev,{"commits":[{"added":["data/x/books/b/visual-analysis-corrections.v1.json"],"removed":["data/y/books/c/visual-analysis-corrections.v1.json"]}]})
  rows=changed_correction_paths(ev,self.root);self.assertEqual(2,len(rows));self.assertEqual(("b",True),(rows[0][0].parent.name,rows[0][1]));self.assertEqual(("c",False),(rows[1][0].parent.name,rows[1][1]))
if __name__=="__main__":unittest.main()
