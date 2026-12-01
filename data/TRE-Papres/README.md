# BPSC TRE Computer Science previous-year paper workspace

This folder is the durable home for the TRE 1.0, TRE 2.0 and TRE 3.0 source register, paper analysis and reviewed portable assessment packages for the QuantaEdge **BPSC TRE Computer Science — Previous-Year Practice Series** course.

## Planned course presentation

- Course: **BPSC TRE Computer Science — Previous-Year Practice Series**
- Stable course key: `BPSC_TRE_CS_PYQ_SERIES` (separate from the historical/rejected `TRE4` course)
- Chapter: **Prev years**
- Assessments: one independent practice test for each of TRE 1.0, TRE 2.0 and TRE 3.0
- Each attempt must use QuantaEdge's existing course-bound assessment engine so its scores, timing, attempts and question analytics contribute to the selected course and assessment.
- The source package must not encode a school class (6/7/8 or otherwise). Course/institution association belongs to a separate, validated import/deployment step.

## Current source status

- `source-register.json` records the three source booklets, their hashes and exact source question identity rules.
- `answer-keys.json` is the adopted final-key registry for the supplied booklet series: TRE 1.0 Series A (120), TRE 2.0 Series A (150), and TRE 3.0 Set E (150).
- Key coverage is complete by source identity, not array position. The deleted items are TRE 1.0 Q84, TRE 2.0 Q104 and TRE 3.0 General Studies Q52 and Q69. TRE 3.0 language IDs E-1 through E-8 and H-9 through H-30 are preserved.
- Each keyed answer carries its final-key document title, published status, source URL, booklet series and question number. The key value E remains an ordinary historical answer option; it is not the synthetic BPSC TRE-4 mock skip control.
- `question-corrections.json` records page-verified, source-hash-guarded repairs for TRE 1.0 GS Q2, Q4 and Q25. Q4/Q25 had a stem/option alignment defect in extraction; all repairs remain human-review pending.
- `explanations.json` currently contains six concise bilingual proposals for TRE 1.0 GS Q1–Q6. They are matched to the exact final-key letter and source PDF hash, but remain `PROPOSED_PENDING_HUMAN_REVIEW`. Of the 416 non-deleted question identities, 410 still need explanation proposals grounded in their source stems and options. The four deleted-key items must not receive invented answer explanations; their scoring treatment remains unresolved.
- Question wording, Hindi reconstruction and concise explanations remain separate review gates. A green extraction workflow does not mean the paper is ready for students.

## Review and release safety

All imported question/answer packages must remain `DRAFT`, `PENDING_HUMAN_REVIEW`, and `student_delivery_allowed: false` until a named reviewer checks the original question, options, proposed answer, explanation, source location, official key where available, and topic classification. AI-assisted answer explanations are proposals, not an official answer key.

Use the portable schema and validator documented in `docs/product/portable-assessment-pipeline.md`. No package file by itself creates a course, a chapter, an assessment database row, or student-visible content.
