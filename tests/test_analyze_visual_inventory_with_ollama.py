i
m
p
o
r
t
 
b

from PIL import Image
a
s
from PIL import Image

e
6
4


i
m
p
o
r
t
 
h
a
s
h
l
i
b
    def _write_image(self, path, size=(320, 240)):
        Image.new("RGB", size, (245, 245, 245)).save(path, format="JPEG", quality=90)



i
m
p
        self._write_image(self.asset_path, (1200, 1600))
r
t
 
i
o


i
m
p
o
r
t
 
j
s
o
n


i
m
p
        self.assertEqual("object", payload["format"]["type"])
        self.assertIn("visual_summary", payload["format"]["required"])
        self.assertIn("visual_type", payload["format"]["properties"])
        self.assertFalse(payload["format"]["additionalProperties"])
o
        sent_bytes = base64.b64decode(payload["messages"][0]["images"][0])
        with Image.open(io.BytesIO(sent_bytes)) as sent_image:
            self.assertEqual("JPEG", sent_image.format)
            self.assertLessEqual(max(sent_image.size), 960)
t
 
t
e
m
p
f
i
l
e


i
m
p
o
r
t
 
u
n
i
t
t
e
s
        vision_input = result["results"][0]["vision_input"]
        self.assertEqual("max-edge-960-jpeg-q82-v1", vision_input["profile"])
        self.assertEqual([1200, 1600], [vision_input["source_width"], vision_input["source_height"]])
        self.assertEqual([720, 960], [vision_input["inference_width"], vision_input["inference_height"]])
        self.assertEqual(64, len(vision_input["sha256"]))
        self.assertGreater(vision_input["byte_count"], 0)
t


f
    def test_oversized_figure_is_downscaled_only_for_model_input(self):
        image = Image.new("RGB", (5000, 2500), (30, 120, 180))
        image.save(self.asset_path, format="JPEG", quality=95)
        original_bytes = self.asset_path.read_bytes()
        original_hash = hashlib.sha256(original_bytes).hexdigest()
        seen = {}

        def inspect_downscaled_input(request, timeout=180):
            payload = json.loads(request.data.decode("utf-8"))
            model_bytes = base64.b64decode(payload["messages"][0]["images"][0])
            with Image.open(io.BytesIO(model_bytes)) as model_image:
                seen["dimensions"] = model_image.size
                self.assertLessEqual(max(model_image.size), 4096)
                self.assertEqual((4096, 2048), model_image.size)
            return FakeResponse({"message": {"content": json.dumps({
                "visual_summary": "A textbook figure.",
                "visual_type": "illustration",
                "visible_text": [],
                "concepts": ["science"],
                "context_relation": "Figure for the current source page.",
                "limitations": [],
            })}})

        result = analyze_one(
            self.root,
            {
                "asset_id": "large-figure",
                "kind": "embedded_image",
                "asset_path": self.asset_path.name,
                "asset_sha256": original_hash,
                "media_type": "image/jpeg",
                "source_book_id": "book-c6-science",
                "source_pdf_sha256": "a" * 64,
                "source_pdf_page_number": 12,
                "page_text_context": "Large textbook figure",
            },
            endpoint="http://127.0.0.1:11434",
            model="qwen2.5vl:3b",
            opener=inspect_downscaled_input,
        )

        self.assertEqual((4096, 2048), seen["dimensions"])
        self.assertEqual(
            {
                "original_width": 5000,
                "original_height": 2500,
                "input_width": 4096,
                "input_height": 2048,
                "downscaled": True,
            },
            result["model_input_image"],
        )
        self.assertEqual(original_bytes, self.asset_path.read_bytes())
        self.assertEqual(original_hash, hashlib.sha256(self.asset_path.read_bytes()).hexdigest())

r
o
m
 
c
o
n
t
e
x
t
l
i
b
 
i
m
p
o
r
t
 
r
e
d
i
r
e
c
t
_
s
t
d
    def test_failed_visual_asset_retries_at_most_three_runs_then_becomes_terminal(self):
        output = self.root / "visual-analysis.v1.json"
        def failing_opener(request, timeout=180):
            raise TimeoutError("simulated Ollama request timeout")

        for attempt in range(1, 4):
            result = run_analysis(
                self.inventory_path, endpoint="http://127.0.0.1:11434",
                model="qwen2.5vl:3b", max_assets=1, include_page_previews=True,
                opener=failing_opener, output_path=output,
                resume=attempt > 1, run_id=f"run-{attempt}",
            )
            row = result["results"][0]
            self.assertEqual(attempt, row["attempt_count"])
            self.assertEqual("ANALYSIS_ERROR_TERMINAL" if attempt == 3 else "ANALYSIS_ERROR", row["analysis_status"])
            self.assertEqual(1, result["summary"]["assets_failed"])
            self.assertEqual(1 if attempt == 3 else 0, result["summary"]["assets_terminal_failures"])
            self.assertEqual(0 if attempt == 3 else 1, result["summary"]["assets_retryable_failures"])

        def must_not_retry(*args, **kwargs):
            raise AssertionError("terminal visual failures must not be retried automatically")

        terminal = run_analysis(
            self.inventory_path, endpoint="http://127.0.0.1:11434",
            model="qwen2.5vl:3b", max_assets=1, include_page_previews=True,
            opener=must_not_retry, output_path=output, resume=True, run_id="run-4",
        )
        self.assertEqual(0, terminal["summary"]["assets_processed_this_run"])
        self.assertEqual(1, terminal["summary"]["assets_terminal_failures"])
        self.assertEqual("ANALYSIS_ERROR_TERMINAL", terminal["results"][0]["analysis_status"])

o
u
t


f
r
o
m
        # A pre-resize success remains reusable; don't rerun thousands of valid analyses.
        legacy = json.loads(output.read_text(encoding="utf-8"))
        legacy.pop("model_input_preprocessing_version", None)
        legacy["results"][0].pop("model_input_preprocessing_version", None)
        legacy["results"][0].pop("model_input_image", None)
        output.write_text(json.dumps(legacy), encoding="utf-8")
 
p
a
t
h
l
i
b
 
i
m
p
    def test_legacy_terminal_failures_get_one_fresh_retry_budget_after_preprocessing_upgrade(self):
        output = self.root / "visual-analysis.v1.json"
        legacy = {
            "schema_version": "quantaedge.visual-analysis.v1",
            "analysis_status": "DRAFT_VISION_ANALYSIS_ONLY",
            "source_inventory": self.inventory_path.name,
            "source_book_id": "book-c6-science",
            "source_pdf_sha256": "a" * 64,
            "model_provider": "ollama_local",
            "model": "qwen2.5vl:3b",
            "prompt_version": "visual-analysis-prompt-v2",
            "summary": {"assets_analyzed": 0, "assets_failed": 1},
            "results": [{
                "asset_id": "asset-1",
                "asset_sha256": self.asset_hash,
                "source_book_id": "book-c6-science",
                "source_pdf_sha256": "a" * 64,
                "source_pdf_page_number": 1,
                "asset_path": self.asset_path.name,
                "model": "qwen2.5vl:3b",
                "prompt_version": "visual-analysis-prompt-v2",
                "analysis_status": "ANALYSIS_ERROR_TERMINAL",
                "attempt_count": 3,
                "run_id": "legacy-run",
                "error": "Ollama HTTP 400: image exceeds supported dimensions",
                "human_review_required": True,
                "publication_allowed": False,
            }],
        }
        output.write_text(json.dumps(legacy), encoding="utf-8")
        original = self.asset_path.read_bytes()

        result = run_analysis(
            self.inventory_path,
            endpoint="http://127.0.0.1:11434",
            model="qwen2.5vl:3b",
            max_assets=1,
            include_page_previews=True,
            opener=self._opener,
            output_path=output,
            resume=True,
            run_id="new-preprocessing-run",
        )

        self.assertEqual(1, result["summary"]["assets_processed_this_run"])
        self.assertEqual(1, result["summary"]["assets_analyzed"])
        row = result["results"][0]
        self.assertEqual("DRAFT_REQUIRES_REVIEW", row["analysis_status"])
        self.assertEqual("image-input-max-4096-lanczos-v1", row["model_input_preprocessing_version"])
        self.assertEqual(original, self.asset_path.read_bytes())

o
r
t
 
P
a
t
h


f
r
o
m
 
u
n
i
t
t
e
s
t
.
m
o
c
k
 
i
m
p
o
        self._write_image(replacement_path, (800, 800))
t
 
p
a
t
c
h




f
r
o
m
 
s
c
r
i
p
t
s
.
a
n
a
l
y
z
e
_
v
i
        self._write_image(second_path, (640, 480))
u
a
l
_
i
n
v
e
n
t
o
r
y
_
w
i
t
h
_
o
l
l
a
m
a
 
i
m
p
o
r
t
 
a
n
a
l
y
z
e
_
o
n
e
,
 
r
u
n
_
a
n
a
l
y
s
i
s
,
 
_
j
s
o
n
_
o
b
j
e
c
t
_
f
r
o
m
_
r
e
s
p
o
n
s
e
,
 
m
a
i
n






c
l
        self._write_image(second_path, (640, 480))
s
s
 
F
a
k
e
R
e
s
p
o
n
s
e
:


 
 
 
 
d
e
f
 
_
_
i
n
i
t
_
_
(
s
e
l
f
,
 
d
a
t
a
)
:


 
 
 
 
 
 
 
 
s
e
l
f
.
d
a
t
a
 
=
 
j
s
o
n
.
d
u
m
p
s
(
d
a
t
a
)
.
e
n
c
o
d
e
(
"
u
t
f
-
8
"
)




 
 
 
 
d
e
f
 
_
_
e
n
t
e
r
_
_
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
r
e
t
u
r
n
 
s
e
l
f




 
 
 
 
d
e
f
 
_
_
e
x
i
t
_
_
(
s
e
l
f
,
 
*
a
r
g
s
)
:


 
 
 
 
 
 
 
 
r
e
t
u
r
n
 
F
a
l
s
e




 
 
 
 
d
e
f
 
r
e
a
d
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
r
e
t
u
r
n
 
s
e
l
f
.
d
a
t
a






c
l
a
s
s
 
A
n
a
l
y
z
e
V
i
s
u
a
l
I
n
v
e
n
t
o
r
y
W
i
t
h
O
l
l
a
m
a
T
e
s
t
s
(
u
n
i
t
t
e
s
t
.
T
e
s
t
C
a
s
e
)
:


 
 
 
 
d
e
f
 
s
e
t
U
p
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
s
e
l
f
.
t
e
m
p
 
=
 
t
e
m
p
f
i
l
e
.
T
e
m
p
o
r
a
r
y
D
i
r
e
c
t
o
r
y
(
)


 
 
 
 
 
 
 
 
s
e
l
f
.
r
o
o
t
 
=
 
P
a
t
h
(
s
e
l
f
.
t
e
m
p
.
n
a
m
e
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
t
_
p
a
t
h
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
p
a
g
e
-
0
0
0
1
.
j
p
g
"


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
t
_
p
a
t
h
.
w
r
i
t
e
_
b
y
t
e
s
(
b
"
n
o
t
-
r
e
a
l
-
j
p
e
g
-
b
u
t
-
f
a
k
e
-
t
r
a
n
s
p
o
r
t
-
f
i
x
t
u
r
e
"
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
t
_
h
a
s
h
 
=
 
h
a
s
h
l
i
b
.
s
h
a
2
5
6
(
s
e
l
f
.
a
s
s
e
t
_
p
a
t
h
.
r
e
a
d
_
b
y
t
e
s
(
)
)
.
h
e
x
d
i
g
e
s
t
(
)


 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
v
i
s
u
a
l
-
i
n
v
e
n
t
o
r
y
.
v
1
.
j
s
o
n
"


 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
w
r
i
t
e
_
t
e
x
t
(
j
s
o
n
.
d
u
m
p
s
(
{


 
 
 
 
 
 
 
 
 
 
 
 
"
s
c
h
e
m
a
_
v
e
r
s
i
o
n
"
:
 
"
q
u
a
n
t
a
e
d
g
e
.
v
i
s
u
a
l
-
i
n
v
e
n
t
o
r
y
.
v
1
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
s
o
u
r
c
e
"
:
 
{
"
b
o
o
k
_
i
d
"
:
 
"
b
o
o
k
-
c
6
-
s
c
i
e
n
c
e
"
,
 
"
p
d
f
_
s
h
a
2
5
6
"
:
 
"
a
"
 
*
 
6
4
}
,


 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
s
"
:
 
[
{


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
_
i
d
"
:
 
"
a
s
s
e
t
-
1
"
,
 
"
k
i
n
d
"
:
 
"
p
a
g
e
_
p
r
e
v
i
e
w
"
,
 
"
s
o
u
r
c
e
_
b
o
o
k
_
i
d
"
:
 
"
b
o
o
k
-
c
6
-
s
c
i
e
n
c
e
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
s
o
u
r
c
e
_
p
d
f
_
s
h
a
2
5
6
"
:
 
"
a
"
 
*
 
6
4
,
 
"
s
o
u
r
c
e
_
p
d
f
_
p
a
g
e
_
n
u
m
b
e
r
"
:
 
1
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
_
p
a
t
h
"
:
 
s
e
l
f
.
a
s
s
e
t
_
p
a
t
h
.
n
a
m
e
,
 
"
a
s
s
e
t
_
s
h
a
2
5
6
"
:
 
s
e
l
f
.
a
s
s
e
t
_
h
a
s
h
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
m
e
d
i
a
_
t
y
p
e
"
:
 
"
i
m
a
g
e
/
j
p
e
g
"
,
 
"
p
a
g
e
_
t
e
x
t
_
c
o
n
t
e
x
t
"
:
 
"
W
a
t
e
r
 
c
y
c
l
e
"
,


 
 
 
 
 
 
 
 
 
 
 
 
}
]
,


 
 
 
 
 
 
 
 
}
)
,
 
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)




 
 
 
 
d
e
f
 
t
e
a
r
D
o
w
n
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
s
e
l
f
.
t
e
m
p
.
c
l
e
a
n
u
p
(
)




 
 
 
 
d
e
f
 
_
o
p
e
n
e
r
(
s
e
l
f
,
 
r
e
q
u
e
s
t
,
 
t
i
m
e
o
u
t
=
1
8
0
)
:


 
 
 
 
 
 
 
 
p
a
y
l
o
a
d
 
=
 
j
s
o
n
.
l
o
a
d
s
(
r
e
q
u
e
s
t
.
d
a
t
a
.
d
e
c
o
d
e
(
"
u
t
f
-
8
"
)
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
p
a
y
l
o
a
d
[
"
m
o
d
e
l
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
8
1
9
2
,
 
p
a
y
l
o
a
d
[
"
o
p
t
i
o
n
s
"
]
[
"
n
u
m
_
c
t
x
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
0
2
4
,
 
p
a
y
l
o
a
d
[
"
o
p
t
i
o
n
s
"
]
[
"
n
u
m
_
p
r
e
d
i
c
t
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
"
W
a
t
e
r
 
c
y
c
l
e
"
,
 
p
a
y
l
o
a
d
[
"
m
e
s
s
a
g
e
s
"
]
[
0
]
[
"
c
o
n
t
e
n
t
"
]
.
s
p
l
i
t
(
"
N
e
a
r
b
y
 
e
x
t
r
a
c
t
e
d
 
p
a
g
e
 
t
e
x
t
"
)
[
1
]
.
s
p
l
i
t
l
i
n
e
s
(
)
[
1
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
b
a
s
e
6
4
.
b
6
4
e
n
c
o
d
e
(
s
e
l
f
.
a
s
s
e
t
_
p
a
t
h
.
r
e
a
d
_
b
y
t
e
s
(
)
)
.
d
e
c
o
d
e
(
"
a
s
c
i
i
"
)
,
 
p
a
y
l
o
a
d
[
"
m
e
s
s
a
g
e
s
"
]
[
0
]
[
"
i
m
a
g
e
s
"
]
[
0
]
)


 
 
 
 
 
 
 
 
r
e
t
u
r
n
 
F
a
k
e
R
e
s
p
o
n
s
e
(
{
"
m
e
s
s
a
g
e
"
:
 
{
"
c
o
n
t
e
n
t
"
:
 
j
s
o
n
.
d
u
m
p
s
(
{


 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
u
a
l
_
s
u
m
m
a
r
y
"
:
 
"
A
 
w
a
t
e
r
-
c
y
c
l
e
 
d
i
a
g
r
a
m
.
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
u
a
l
_
t
y
p
e
"
:
 
"
d
i
a
g
r
a
m
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
i
b
l
e
_
t
e
x
t
"
:
 
[
"
W
a
t
e
r
"
]
,


 
 
 
 
 
 
 
 
 
 
 
 
"
c
o
n
c
e
p
t
s
"
:
 
[
"
w
a
t
e
r
 
c
y
c
l
e
"
]
,


 
 
 
 
 
 
 
 
 
 
 
 
"
c
o
n
t
e
x
t
_
r
e
l
a
t
i
o
n
"
:
 
"
T
h
e
 
p
a
g
e
 
t
e
x
t
 
d
i
s
c
u
s
s
e
s
 
w
a
t
e
r
.
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
l
i
m
i
t
a
t
i
o
n
s
"
:
 
[
"
S
o
m
e
 
l
a
b
e
l
s
 
m
a
y
 
b
e
 
s
m
a
l
l
.
"
]
,


 
 
 
 
 
 
 
 
}
)
}
}
)




 
 
 
 
d
e
f
 
t
e
s
t
_
w
r
i
t
e
s
_
s
e
p
a
r
a
t
e
_
r
e
v
i
e
w
_
o
n
l
y
_
a
n
a
l
y
s
i
s
_
a
n
d
_
d
o
e
s
_
n
o
t
_
c
h
a
n
g
e
_
i
n
v
e
n
t
o
r
y
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
o
r
i
g
i
n
a
l
 
=
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
r
e
a
d
_
b
y
t
e
s
(
)


 
 
 
 
 
 
 
 
p
r
o
g
r
e
s
s
 
=
 
i
o
.
S
t
r
i
n
g
I
O
(
)


 
 
 
 
 
 
 
 
w
i
t
h
 
r
e
d
i
r
e
c
t
_
s
t
d
o
u
t
(
p
r
o
g
r
e
s
s
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
e
s
u
l
t
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
)


 
 
 
 
 
 
 
 
p
r
o
g
r
e
s
s
_
t
e
x
t
 
=
 
p
r
o
g
r
e
s
s
.
g
e
t
v
a
l
u
e
(
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
[
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
]
 
S
T
A
R
T
 
1
/
1
 
a
s
s
e
t
_
i
d
=
a
s
s
e
t
-
1
"
,
 
p
r
o
g
r
e
s
s
_
t
e
x
t
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
[
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
]
 
R
E
S
U
L
T
 
a
s
s
e
t
_
i
d
=
a
s
s
e
t
-
1
 
s
t
a
t
u
s
=
D
R
A
F
T
_
R
E
Q
U
I
R
E
S
_
R
E
V
I
E
W
"
,
 
p
r
o
g
r
e
s
s
_
t
e
x
t
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
[
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
]
 
C
H
E
C
K
P
O
I
N
T
 
s
a
v
e
d
"
,
 
p
r
o
g
r
e
s
s
_
t
e
x
t
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
[
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
]
 
B
A
T
C
H
_
C
O
M
P
L
E
T
E
"
,
 
p
r
o
g
r
e
s
s
_
t
e
x
t
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
"
D
R
A
F
T
_
V
I
S
I
O
N
_
A
N
A
L
Y
S
I
S
_
O
N
L
Y
"
,
 
r
e
s
u
l
t
[
"
a
n
a
l
y
s
i
s
_
s
t
a
t
u
s
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
r
e
s
u
l
t
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
a
n
a
l
y
z
e
d
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
F
a
l
s
e
(
r
e
s
u
l
t
[
"
s
u
m
m
a
r
y
"
]
[
"
p
u
b
l
i
c
a
t
i
o
n
_
a
l
l
o
w
e
d
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
"
d
i
a
g
r
a
m
"
,
 
r
e
s
u
l
t
[
"
r
e
s
u
l
t
s
"
]
[
0
]
[
"
a
n
a
l
y
s
i
s
"
]
[
"
v
i
s
u
a
l
_
t
y
p
e
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
o
r
i
g
i
n
a
l
,
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
r
e
a
d
_
b
y
t
e
s
(
)
)






 
 
 
 
d
e
f
 
t
e
s
t
_
u
n
k
n
o
w
n
_
v
i
s
u
a
l
_
t
y
p
e
_
i
s
_
c
o
n
s
e
r
v
a
t
i
v
e
l
y
_
n
o
r
m
a
l
i
z
e
d
_
f
o
r
_
r
e
v
i
e
w
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
r
e
s
u
l
t
 
=
 
_
j
s
o
n
_
o
b
j
e
c
t
_
f
r
o
m
_
r
e
s
p
o
n
s
e
(
{


 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
u
a
l
_
s
u
m
m
a
r
y
"
:
 
"
A
 
s
c
i
e
n
c
e
 
i
l
l
u
s
t
r
a
t
i
o
n
.
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
u
a
l
_
t
y
p
e
"
:
 
"
s
c
i
e
n
t
i
f
i
c
_
d
i
a
g
r
a
m
_
t
h
i
n
g
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
i
b
l
e
_
t
e
x
t
"
:
 
[
]
,


 
 
 
 
 
 
 
 
 
 
 
 
"
c
o
n
c
e
p
t
s
"
:
 
[
"
s
c
i
e
n
c
e
"
]
,


 
 
 
 
 
 
 
 
 
 
 
 
"
c
o
n
t
e
x
t
_
r
e
l
a
t
i
o
n
"
:
 
"
S
u
p
p
o
r
t
s
 
t
h
e
 
n
e
a
r
b
y
 
t
o
p
i
c
.
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
l
i
m
i
t
a
t
i
o
n
s
"
:
 
[
]
,


 
 
 
 
 
 
 
 
}
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
"
u
n
c
e
r
t
a
i
n
"
,
 
r
e
s
u
l
t
[
"
v
i
s
u
a
l
_
t
y
p
e
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
T
r
u
e
(
a
n
y
(
"
n
o
r
m
a
l
i
z
e
d
 
t
o
 
u
n
c
e
r
t
a
i
n
"
 
i
n
 
i
t
e
m
 
f
o
r
 
i
t
e
m
 
i
n
 
r
e
s
u
l
t
[
"
l
i
m
i
t
a
t
i
o
n
s
"
]
)
)




 
 
 
 
d
e
f
 
t
e
s
t
_
r
e
j
e
c
t
s
_
i
n
v
a
l
i
d
_
v
i
s
i
o
n
_
c
o
n
t
e
x
t
_
b
u
d
g
e
t
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
w
i
t
h
 
s
e
l
f
.
a
s
s
e
r
t
R
a
i
s
e
s
R
e
g
e
x
(
V
a
l
u
e
E
r
r
o
r
,
 
"
n
u
m
_
c
t
x
"
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
u
n
_
a
n
a
l
y
s
i
s
(
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,
 
n
u
m
_
c
t
x
=
2
0
4
8
,
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
)




 
 
 
 
d
e
f
 
t
e
s
t
_
r
e
j
e
c
t
s
_
n
o
n
_
l
o
o
p
b
a
c
k
_
e
n
d
p
o
i
n
t
_
b
e
f
o
r
e
_
r
e
q
u
e
s
t
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
w
i
t
h
 
s
e
l
f
.
a
s
s
e
r
t
R
a
i
s
e
s
R
e
g
e
x
(
V
a
l
u
e
E
r
r
o
r
,
 
"
l
o
o
p
b
a
c
k
 
H
T
T
P
"
)
:


 
 
 
 
 
 
 
 
 
 
 
 
a
n
a
l
y
z
e
_
o
n
e
(
s
e
l
f
.
r
o
o
t
,
 
{


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
_
p
a
t
h
"
:
 
s
e
l
f
.
a
s
s
e
t
_
p
a
t
h
.
n
a
m
e
,
 
"
a
s
s
e
t
_
s
h
a
2
5
6
"
:
 
s
e
l
f
.
a
s
s
e
t
_
h
a
s
h
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
m
e
d
i
a
_
t
y
p
e
"
:
 
"
i
m
a
g
e
/
j
p
e
g
"
,
 
"
s
o
u
r
c
e
_
b
o
o
k
_
i
d
"
:
 
"
b
o
o
k
-
c
6
-
s
c
i
e
n
c
e
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
s
o
u
r
c
e
_
p
d
f
_
p
a
g
e
_
n
u
m
b
e
r
"
:
 
1
,


 
 
 
 
 
 
 
 
 
 
 
 
}
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
s
:
/
/
e
x
a
m
p
l
e
.
c
o
m
"
,
 
m
o
d
e
l
=
"
v
i
s
i
o
n
"
,
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
)




 
 
 
 
d
e
f
 
t
e
s
t
_
r
e
j
e
c
t
s
_
a
s
s
e
t
_
h
a
s
h
_
m
i
s
m
a
t
c
h
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
w
i
t
h
 
s
e
l
f
.
a
s
s
e
r
t
R
a
i
s
e
s
R
e
g
e
x
(
V
a
l
u
e
E
r
r
o
r
,
 
"
S
H
A
-
2
5
6
"
)
:


 
 
 
 
 
 
 
 
 
 
 
 
a
n
a
l
y
z
e
_
o
n
e
(
s
e
l
f
.
r
o
o
t
,
 
{


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
_
p
a
t
h
"
:
 
s
e
l
f
.
a
s
s
e
t
_
p
a
t
h
.
n
a
m
e
,
 
"
a
s
s
e
t
_
s
h
a
2
5
6
"
:
 
"
0
"
 
*
 
6
4
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
m
e
d
i
a
_
t
y
p
e
"
:
 
"
i
m
a
g
e
/
j
p
e
g
"
,
 
"
s
o
u
r
c
e
_
b
o
o
k
_
i
d
"
:
 
"
b
o
o
k
-
c
6
-
s
c
i
e
n
c
e
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
s
o
u
r
c
e
_
p
d
f
_
p
a
g
e
_
n
u
m
b
e
r
"
:
 
1
,


 
 
 
 
 
 
 
 
 
 
 
 
}
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,
 
m
o
d
e
l
=
"
v
i
s
i
o
n
"
,
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
)






 
 
 
 
d
e
f
 
t
e
s
t
_
r
e
s
u
m
e
_
s
k
i
p
s
_
s
u
c
c
e
s
s
f
u
l
_
m
a
t
c
h
i
n
g
_
a
s
s
e
t
_
c
h
e
c
k
p
o
i
n
t
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
o
u
t
p
u
t
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
.
v
1
.
j
s
o
n
"


 
 
 
 
 
 
 
 
f
i
r
s
t
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
f
i
r
s
t
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
a
n
a
l
y
z
e
d
"
]
)




 
 
 
 
 
 
 
 
d
e
f
 
m
u
s
t
_
n
o
t
_
c
a
l
l
(
*
a
r
g
s
,
 
*
*
k
w
a
r
g
s
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
a
i
s
e
 
A
s
s
e
r
t
i
o
n
E
r
r
o
r
(
"
a
 
m
a
t
c
h
i
n
g
 
s
u
c
c
e
s
s
f
u
l
 
a
s
s
e
t
 
m
u
s
t
 
n
o
t
 
b
e
 
r
e
-
a
n
a
l
y
z
e
d
"
)




 
 
 
 
 
 
 
 
r
e
s
u
m
e
d
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
m
u
s
t
_
n
o
t
_
c
a
l
l
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,
 
r
e
s
u
m
e
=
T
r
u
e
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
s
k
i
p
p
e
d
_
f
r
o
m
_
c
h
e
c
k
p
o
i
n
t
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
a
n
a
l
y
z
e
d
"
]
)




 
 
 
 
d
e
f
 
t
e
s
t
_
r
e
s
u
m
e
_
r
e
a
n
a
l
y
z
e
s
_
l
e
g
a
c
y
_
s
u
c
c
e
s
s
_
w
i
t
h
o
u
t
_
c
o
n
t
e
x
t
_
f
i
n
g
e
r
p
r
i
n
t
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
o
u
t
p
u
t
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
.
v
1
.
j
s
o
n
"


 
 
 
 
 
 
 
 
f
i
r
s
t
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
f
i
r
s
t
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
a
n
a
l
y
z
e
d
"
]
)


 
 
 
 
 
 
 
 
l
e
g
a
c
y
 
=
 
j
s
o
n
.
l
o
a
d
s
(
o
u
t
p
u
t
.
r
e
a
d
_
t
e
x
t
(
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)
)


 
 
 
 
 
 
 
 
l
e
g
a
c
y
[
"
r
e
s
u
l
t
s
"
]
[
0
]
.
p
o
p
(
"
p
a
g
e
_
t
e
x
t
_
c
o
n
t
e
x
t
_
s
h
a
2
5
6
"
)


 
 
 
 
 
 
 
 
o
u
t
p
u
t
.
w
r
i
t
e
_
t
e
x
t
(
j
s
o
n
.
d
u
m
p
s
(
l
e
g
a
c
y
)
,
 
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)


 
 
 
 
 
 
 
 
c
a
l
l
s
 
=
 
{
"
c
o
u
n
t
"
:
 
0
}


 
 
 
 
 
 
 
 
d
e
f
 
c
o
u
n
t
e
d
_
o
p
e
n
e
r
(
r
e
q
u
e
s
t
,
 
t
i
m
e
o
u
t
=
1
8
0
)
:


 
 
 
 
 
 
 
 
 
 
 
 
c
a
l
l
s
[
"
c
o
u
n
t
"
]
 
+
=
 
1


 
 
 
 
 
 
 
 
 
 
 
 
r
e
t
u
r
n
 
s
e
l
f
.
_
o
p
e
n
e
r
(
r
e
q
u
e
s
t
,
 
t
i
m
e
o
u
t
)


 
 
 
 
 
 
 
 
r
e
s
u
m
e
d
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
c
o
u
n
t
e
d
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,
 
r
e
s
u
m
e
=
T
r
u
e
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
c
a
l
l
s
[
"
c
o
u
n
t
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
0
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
s
k
i
p
p
e
d
_
f
r
o
m
_
c
h
e
c
k
p
o
i
n
t
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
h
a
s
h
l
i
b
.
s
h
a
2
5
6
(
b
"
W
a
t
e
r
 
c
y
c
l
e
"
)
.
h
e
x
d
i
g
e
s
t
(
)
,
 
r
e
s
u
m
e
d
[
"
r
e
s
u
l
t
s
"
]
[
0
]
[
"
p
a
g
e
_
t
e
x
t
_
c
o
n
t
e
x
t
_
s
h
a
2
5
6
"
]
)




 
 
 
 
d
e
f
 
t
e
s
t
_
r
e
s
u
m
e
_
d
r
o
p
s
_
s
t
a
l
e
_
a
s
s
e
t
_
r
o
w
s
_
w
h
e
n
_
i
n
v
e
n
t
o
r
y
_
c
h
a
n
g
e
s
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
o
u
t
p
u
t
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
.
v
1
.
j
s
o
n
"


 
 
 
 
 
 
 
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
r
e
p
l
a
c
e
m
e
n
t
_
p
a
t
h
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
p
a
g
e
-
0
0
0
2
.
j
p
g
"


 
 
 
 
 
 
 
 
r
e
p
l
a
c
e
m
e
n
t
_
p
a
t
h
.
w
r
i
t
e
_
b
y
t
e
s
(
b
"
r
e
p
l
a
c
e
m
e
n
t
 
v
i
s
u
a
l
 
b
y
t
e
s
"
)


 
 
 
 
 
 
 
 
r
e
p
l
a
c
e
m
e
n
t
_
h
a
s
h
 
=
 
h
a
s
h
l
i
b
.
s
h
a
2
5
6
(
r
e
p
l
a
c
e
m
e
n
t
_
p
a
t
h
.
r
e
a
d
_
b
y
t
e
s
(
)
)
.
h
e
x
d
i
g
e
s
t
(
)


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
 
=
 
j
s
o
n
.
l
o
a
d
s
(
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
r
e
a
d
_
t
e
x
t
(
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)
)


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
[
"
a
s
s
e
t
s
"
]
 
=
 
[
{


 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
_
i
d
"
:
 
"
a
s
s
e
t
-
2
"
,
 
"
k
i
n
d
"
:
 
"
p
a
g
e
_
p
r
e
v
i
e
w
"
,
 
"
s
o
u
r
c
e
_
b
o
o
k
_
i
d
"
:
 
"
b
o
o
k
-
c
6
-
s
c
i
e
n
c
e
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
s
o
u
r
c
e
_
p
d
f
_
s
h
a
2
5
6
"
:
 
"
a
"
 
*
 
6
4
,
 
"
s
o
u
r
c
e
_
p
d
f
_
p
a
g
e
_
n
u
m
b
e
r
"
:
 
2
,


 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
_
p
a
t
h
"
:
 
r
e
p
l
a
c
e
m
e
n
t
_
p
a
t
h
.
n
a
m
e
,
 
"
a
s
s
e
t
_
s
h
a
2
5
6
"
:
 
r
e
p
l
a
c
e
m
e
n
t
_
h
a
s
h
,


 
 
 
 
 
 
 
 
 
 
 
 
"
m
e
d
i
a
_
t
y
p
e
"
:
 
"
i
m
a
g
e
/
j
p
e
g
"
,
 
"
p
a
g
e
_
t
e
x
t
_
c
o
n
t
e
x
t
"
:
 
"
R
a
i
n
f
a
l
l
"
,


 
 
 
 
 
 
 
 
}
]


 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
w
r
i
t
e
_
t
e
x
t
(
j
s
o
n
.
d
u
m
p
s
(
i
n
v
e
n
t
o
r
y
)
,
 
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)




 
 
 
 
 
 
 
 
d
e
f
 
r
e
p
l
a
c
e
m
e
n
t
_
o
p
e
n
e
r
(
r
e
q
u
e
s
t
,
 
t
i
m
e
o
u
t
=
1
8
0
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
e
t
u
r
n
 
F
a
k
e
R
e
s
p
o
n
s
e
(
{
"
m
e
s
s
a
g
e
"
:
 
{
"
c
o
n
t
e
n
t
"
:
 
j
s
o
n
.
d
u
m
p
s
(
{


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
u
a
l
_
s
u
m
m
a
r
y
"
:
 
"
A
 
r
e
p
l
a
c
e
m
e
n
t
 
v
i
s
u
a
l
.
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
u
a
l
_
t
y
p
e
"
:
 
"
d
i
a
g
r
a
m
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
i
b
l
e
_
t
e
x
t
"
:
 
[
]
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
c
o
n
c
e
p
t
s
"
:
 
[
"
r
a
i
n
f
a
l
l
"
]
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
c
o
n
t
e
x
t
_
r
e
l
a
t
i
o
n
"
:
 
"
R
e
l
e
v
a
n
t
 
t
o
 
t
h
e
 
c
u
r
r
e
n
t
 
s
o
u
r
c
e
 
i
n
v
e
n
t
o
r
y
.
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
l
i
m
i
t
a
t
i
o
n
s
"
:
 
[
]
,


 
 
 
 
 
 
 
 
 
 
 
 
}
)
}
}
)




 
 
 
 
 
 
 
 
r
e
s
u
m
e
d
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
r
e
p
l
a
c
e
m
e
n
t
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,
 
r
e
s
u
m
e
=
T
r
u
e
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
0
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
s
k
i
p
p
e
d
_
f
r
o
m
_
c
h
e
c
k
p
o
i
n
t
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
{
"
a
s
s
e
t
-
2
"
}
,
 
{
i
t
e
m
[
"
a
s
s
e
t
_
i
d
"
]
 
f
o
r
 
i
t
e
m
 
i
n
 
r
e
s
u
m
e
d
[
"
r
e
s
u
l
t
s
"
]
}
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
a
n
a
l
y
z
e
d
"
]
)




 
 
 
 
d
e
f
 
t
e
s
t
_
p
r
o
g
r
e
s
s
_
e
x
c
l
u
d
e
s
_
s
t
a
l
e
_
c
o
n
t
e
x
t
_
s
u
c
c
e
s
s
e
s
_
u
n
t
i
l
_
r
e
a
n
a
l
y
z
e
d
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
 
=
 
j
s
o
n
.
l
o
a
d
s
(
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
r
e
a
d
_
t
e
x
t
(
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)
)


 
 
 
 
 
 
 
 
s
e
c
o
n
d
_
p
a
t
h
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
p
a
g
e
-
0
0
0
2
.
j
p
g
"


 
 
 
 
 
 
 
 
s
e
c
o
n
d
_
p
a
t
h
.
w
r
i
t
e
_
b
y
t
e
s
(
b
"
s
e
c
o
n
d
 
f
a
k
e
 
i
m
a
g
e
"
)


 
 
 
 
 
 
 
 
s
e
c
o
n
d
 
=
 
d
i
c
t
(
i
n
v
e
n
t
o
r
y
[
"
a
s
s
e
t
s
"
]
[
0
]
)


 
 
 
 
 
 
 
 
s
e
c
o
n
d
.
u
p
d
a
t
e
(
{


 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
_
i
d
"
:
 
"
a
s
s
e
t
-
2
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
s
o
u
r
c
e
_
p
d
f
_
p
a
g
e
_
n
u
m
b
e
r
"
:
 
2
,


 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
_
p
a
t
h
"
:
 
s
e
c
o
n
d
_
p
a
t
h
.
n
a
m
e
,


 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
_
s
h
a
2
5
6
"
:
 
h
a
s
h
l
i
b
.
s
h
a
2
5
6
(
s
e
c
o
n
d
_
p
a
t
h
.
r
e
a
d
_
b
y
t
e
s
(
)
)
.
h
e
x
d
i
g
e
s
t
(
)
,


 
 
 
 
 
 
 
 
 
 
 
 
"
p
a
g
e
_
t
e
x
t
_
c
o
n
t
e
x
t
"
:
 
"
W
a
t
e
r
 
c
y
c
l
e
"
,


 
 
 
 
 
 
 
 
}
)


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
[
"
a
s
s
e
t
s
"
]
.
a
p
p
e
n
d
(
s
e
c
o
n
d
)


 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
w
r
i
t
e
_
t
e
x
t
(
j
s
o
n
.
d
u
m
p
s
(
i
n
v
e
n
t
o
r
y
)
,
 
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)


 
 
 
 
 
 
 
 
o
u
t
p
u
t
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
.
v
1
.
j
s
o
n
"




 
 
 
 
 
 
 
 
d
e
f
 
s
u
c
c
e
s
s
f
u
l
_
o
p
e
n
e
r
(
r
e
q
u
e
s
t
,
 
t
i
m
e
o
u
t
=
1
8
0
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
e
t
u
r
n
 
F
a
k
e
R
e
s
p
o
n
s
e
(
{
"
m
e
s
s
a
g
e
"
:
 
{
"
c
o
n
t
e
n
t
"
:
 
j
s
o
n
.
d
u
m
p
s
(
{


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
u
a
l
_
s
u
m
m
a
r
y
"
:
 
"
A
 
w
a
t
e
r
-
c
y
c
l
e
 
d
i
a
g
r
a
m
.
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
u
a
l
_
t
y
p
e
"
:
 
"
d
i
a
g
r
a
m
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
i
b
l
e
_
t
e
x
t
"
:
 
[
"
W
a
t
e
r
"
]
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
c
o
n
c
e
p
t
s
"
:
 
[
"
w
a
t
e
r
 
c
y
c
l
e
"
]
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
c
o
n
t
e
x
t
_
r
e
l
a
t
i
o
n
"
:
 
"
R
e
l
a
t
e
d
 
t
o
 
n
e
a
r
b
y
 
p
a
g
e
 
t
e
x
t
.
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
l
i
m
i
t
a
t
i
o
n
s
"
:
 
[
]
,


 
 
 
 
 
 
 
 
 
 
 
 
}
)
}
}
)




 
 
 
 
 
 
 
 
i
n
i
t
i
a
l
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
2
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
s
u
c
c
e
s
s
f
u
l
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
2
,
 
i
n
i
t
i
a
l
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
a
n
a
l
y
z
e
d
"
]
)




 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
 
=
 
j
s
o
n
.
l
o
a
d
s
(
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
r
e
a
d
_
t
e
x
t
(
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)
)


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
[
"
a
s
s
e
t
s
"
]
[
0
]
[
"
p
a
g
e
_
t
e
x
t
_
c
o
n
t
e
x
t
"
]
 
=
 
"
C
h
a
n
g
e
d
 
e
x
t
r
a
c
t
i
o
n
 
c
o
n
t
e
x
t
"


 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
w
r
i
t
e
_
t
e
x
t
(
j
s
o
n
.
d
u
m
p
s
(
i
n
v
e
n
t
o
r
y
)
,
 
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)




 
 
 
 
 
 
 
 
p
r
o
g
r
e
s
s
 
=
 
i
o
.
S
t
r
i
n
g
I
O
(
)


 
 
 
 
 
 
 
 
w
i
t
h
 
r
e
d
i
r
e
c
t
_
s
t
d
o
u
t
(
p
r
o
g
r
e
s
s
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
e
s
u
m
e
d
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
s
u
c
c
e
s
s
f
u
l
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,
 
r
e
s
u
m
e
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
o
u
t
p
u
t
_
t
e
x
t
 
=
 
p
r
o
g
r
e
s
s
.
g
e
t
v
a
l
u
e
(
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
1
/
2
 
a
n
a
l
y
z
e
d
 
(
5
0
.
0
%
)
"
,
 
o
u
t
p
u
t
_
t
e
x
t
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
2
/
2
 
a
n
a
l
y
z
e
d
 
(
1
0
0
.
0
%
)
"
,
 
o
u
t
p
u
t
_
t
e
x
t
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
2
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
a
n
a
l
y
z
e
d
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
s
k
i
p
p
e
d
_
f
r
o
m
_
c
h
e
c
k
p
o
i
n
t
"
]
)




 
 
 
 
d
e
f
 
t
e
s
t
_
r
e
s
u
m
e
_
r
e
a
n
a
l
y
z
e
s
_
w
h
e
n
_
p
a
g
e
_
t
e
x
t
_
c
o
n
t
e
x
t
_
c
h
a
n
g
e
s
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
o
u
t
p
u
t
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
.
v
1
.
j
s
o
n
"


 
 
 
 
 
 
 
 
f
i
r
s
t
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
o
l
d
_
c
o
n
t
e
x
t
_
h
a
s
h
 
=
 
f
i
r
s
t
[
"
r
e
s
u
l
t
s
"
]
[
0
]
[
"
p
a
g
e
_
t
e
x
t
_
c
o
n
t
e
x
t
_
s
h
a
2
5
6
"
]


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
 
=
 
j
s
o
n
.
l
o
a
d
s
(
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
r
e
a
d
_
t
e
x
t
(
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)
)


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
[
"
a
s
s
e
t
s
"
]
[
0
]
[
"
p
a
g
e
_
t
e
x
t
_
c
o
n
t
e
x
t
"
]
 
=
 
"
R
a
i
n
f
a
l
l
 
a
n
d
 
c
l
o
u
d
s
"


 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
w
r
i
t
e
_
t
e
x
t
(
j
s
o
n
.
d
u
m
p
s
(
i
n
v
e
n
t
o
r
y
)
,
 
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)




 
 
 
 
 
 
 
 
d
e
f
 
c
h
a
n
g
e
d
_
c
o
n
t
e
x
t
_
o
p
e
n
e
r
(
r
e
q
u
e
s
t
,
 
t
i
m
e
o
u
t
=
1
8
0
)
:


 
 
 
 
 
 
 
 
 
 
 
 
p
a
y
l
o
a
d
 
=
 
j
s
o
n
.
l
o
a
d
s
(
r
e
q
u
e
s
t
.
d
a
t
a
.
d
e
c
o
d
e
(
"
u
t
f
-
8
"
)
)


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
R
a
i
n
f
a
l
l
 
a
n
d
 
c
l
o
u
d
s
"
,
 
p
a
y
l
o
a
d
[
"
m
e
s
s
a
g
e
s
"
]
[
0
]
[
"
c
o
n
t
e
n
t
"
]
)


 
 
 
 
 
 
 
 
 
 
 
 
r
e
t
u
r
n
 
F
a
k
e
R
e
s
p
o
n
s
e
(
{
"
m
e
s
s
a
g
e
"
:
 
{
"
c
o
n
t
e
n
t
"
:
 
j
s
o
n
.
d
u
m
p
s
(
{


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
u
a
l
_
s
u
m
m
a
r
y
"
:
 
"
A
 
r
a
i
n
f
a
l
l
 
d
i
a
g
r
a
m
.
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
u
a
l
_
t
y
p
e
"
:
 
"
d
i
a
g
r
a
m
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
v
i
s
i
b
l
e
_
t
e
x
t
"
:
 
[
]
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
c
o
n
c
e
p
t
s
"
:
 
[
"
r
a
i
n
f
a
l
l
"
]
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
c
o
n
t
e
x
t
_
r
e
l
a
t
i
o
n
"
:
 
"
M
a
t
c
h
e
s
 
t
h
e
 
u
p
d
a
t
e
d
 
p
a
g
e
 
t
e
x
t
.
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
l
i
m
i
t
a
t
i
o
n
s
"
:
 
[
]
,


 
 
 
 
 
 
 
 
 
 
 
 
}
)
}
}
)




 
 
 
 
 
 
 
 
r
e
s
u
m
e
d
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
c
h
a
n
g
e
d
_
c
o
n
t
e
x
t
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,
 
r
e
s
u
m
e
=
T
r
u
e
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
0
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
s
k
i
p
p
e
d
_
f
r
o
m
_
c
h
e
c
k
p
o
i
n
t
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
N
o
t
E
q
u
a
l
(
o
l
d
_
c
o
n
t
e
x
t
_
h
a
s
h
,
 
r
e
s
u
m
e
d
[
"
r
e
s
u
l
t
s
"
]
[
0
]
[
"
p
a
g
e
_
t
e
x
t
_
c
o
n
t
e
x
t
_
s
h
a
2
5
6
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
"
A
 
r
a
i
n
f
a
l
l
 
d
i
a
g
r
a
m
.
"
,
 
r
e
s
u
m
e
d
[
"
r
e
s
u
l
t
s
"
]
[
0
]
[
"
a
n
a
l
y
s
i
s
"
]
[
"
v
i
s
u
a
l
_
s
u
m
m
a
r
y
"
]
)




 
 
 
 
d
e
f
 
t
e
s
t
_
r
e
s
u
m
e
_
r
e
j
e
c
t
s
_
c
h
a
n
g
e
d
_
m
o
d
e
l
_
o
r
_
s
o
u
r
c
e
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
o
u
t
p
u
t
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
.
v
1
.
j
s
o
n
"


 
 
 
 
 
 
 
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
w
i
t
h
 
s
e
l
f
.
a
s
s
e
r
t
R
a
i
s
e
s
R
e
g
e
x
(
V
a
l
u
e
E
r
r
o
r
,
 
"
m
o
d
e
l
 
o
r
 
p
r
o
m
p
t
 
v
e
r
s
i
o
n
 
c
h
a
n
g
e
d
"
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
a
n
o
t
h
e
r
-
m
o
d
e
l
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,
 
r
e
s
u
m
e
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
)






 
 
 
 
d
e
f
 
t
e
s
t
_
s
a
m
e
_
r
u
n
n
e
r
_
r
u
n
_
s
k
i
p
s
_
f
a
i
l
e
d
_
a
s
s
e
t
_
t
o
_
r
e
a
c
h
_
n
e
x
t
_
b
a
t
c
h
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
 
=
 
j
s
o
n
.
l
o
a
d
s
(
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
r
e
a
d
_
t
e
x
t
(
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)
)


 
 
 
 
 
 
 
 
s
e
c
o
n
d
_
p
a
t
h
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
p
a
g
e
-
0
0
0
2
.
j
p
g
"


 
 
 
 
 
 
 
 
s
e
c
o
n
d
_
p
a
t
h
.
w
r
i
t
e
_
b
y
t
e
s
(
b
"
s
e
c
o
n
d
 
f
a
k
e
 
i
m
a
g
e
"
)


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
[
"
a
s
s
e
t
s
"
]
.
a
p
p
e
n
d
(
{


 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
_
i
d
"
:
 
"
a
s
s
e
t
-
2
"
,
 
"
k
i
n
d
"
:
 
"
p
a
g
e
_
p
r
e
v
i
e
w
"
,
 
"
s
o
u
r
c
e
_
b
o
o
k
_
i
d
"
:
 
"
b
o
o
k
-
c
6
-
s
c
i
e
n
c
e
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
s
o
u
r
c
e
_
p
d
f
_
s
h
a
2
5
6
"
:
 
"
a
"
 
*
 
6
4
,
 
"
s
o
u
r
c
e
_
p
d
f
_
p
a
g
e
_
n
u
m
b
e
r
"
:
 
2
,


 
 
 
 
 
 
 
 
 
 
 
 
"
a
s
s
e
t
_
p
a
t
h
"
:
 
s
e
c
o
n
d
_
p
a
t
h
.
n
a
m
e
,
 
"
a
s
s
e
t
_
s
h
a
2
5
6
"
:
 
h
a
s
h
l
i
b
.
s
h
a
2
5
6
(
s
e
c
o
n
d
_
p
a
t
h
.
r
e
a
d
_
b
y
t
e
s
(
)
)
.
h
e
x
d
i
g
e
s
t
(
)
,


 
 
 
 
 
 
 
 
 
 
 
 
"
m
e
d
i
a
_
t
y
p
e
"
:
 
"
i
m
a
g
e
/
j
p
e
g
"
,
 
"
p
a
g
e
_
t
e
x
t
_
c
o
n
t
e
x
t
"
:
 
"
R
a
i
n
f
a
l
l
"
,


 
 
 
 
 
 
 
 
}
)


 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
w
r
i
t
e
_
t
e
x
t
(
j
s
o
n
.
d
u
m
p
s
(
i
n
v
e
n
t
o
r
y
)
,
 
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)


 
 
 
 
 
 
 
 
o
u
t
p
u
t
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
.
v
1
.
j
s
o
n
"




 
 
 
 
 
 
 
 
d
e
f
 
f
a
i
l
(
*
a
r
g
s
,
 
*
*
k
w
a
r
g
s
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
a
i
s
e
 
R
u
n
t
i
m
e
E
r
r
o
r
(
"
t
e
m
p
o
r
a
r
y
 
m
o
d
e
l
 
f
a
i
l
u
r
e
"
)




 
 
 
 
 
 
 
 
f
i
r
s
t
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
f
a
i
l
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,
 
r
u
n
_
i
d
=
"
r
u
n
-
1
2
3
"
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
f
i
r
s
t
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
p
r
o
c
e
s
s
e
d
_
t
h
i
s
_
r
u
n
"
]
)


 
 
 
 
 
 
 
 
r
e
s
u
m
e
d
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
f
a
i
l
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,
 
r
e
s
u
m
e
=
T
r
u
e
,
 
r
u
n
_
i
d
=
"
r
u
n
-
1
2
3
"
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
p
r
o
c
e
s
s
e
d
_
t
h
i
s
_
r
u
n
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
{
"
a
s
s
e
t
-
1
"
,
 
"
a
s
s
e
t
-
2
"
}
,
 
{
i
t
e
m
[
"
a
s
s
e
t
_
i
d
"
]
 
f
o
r
 
i
t
e
m
 
i
n
 
r
e
s
u
m
e
d
[
"
r
e
s
u
l
t
s
"
]
}
)




 
 
 
 
d
e
f
 
t
e
s
t
_
r
e
s
u
m
e
_
r
e
a
n
a
l
y
z
e
s
_
s
u
c
c
e
s
s
f
u
l
_
c
h
e
c
k
p
o
i
n
t
_
w
i
t
h
_
i
n
v
a
l
i
d
_
a
n
a
l
y
s
i
s
_
p
a
y
l
o
a
d
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
o
u
t
p
u
t
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
.
v
1
.
j
s
o
n
"


 
 
 
 
 
 
 
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
a
v
e
d
 
=
 
j
s
o
n
.
l
o
a
d
s
(
o
u
t
p
u
t
.
r
e
a
d
_
t
e
x
t
(
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)
)


 
 
 
 
 
 
 
 
s
a
v
e
d
[
"
r
e
s
u
l
t
s
"
]
[
0
]
[
"
a
n
a
l
y
s
i
s
"
]
.
p
o
p
(
"
c
o
n
c
e
p
t
s
"
)


 
 
 
 
 
 
 
 
o
u
t
p
u
t
.
w
r
i
t
e
_
t
e
x
t
(
j
s
o
n
.
d
u
m
p
s
(
s
a
v
e
d
)
,
 
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)




 
 
 
 
 
 
 
 
c
a
l
l
s
 
=
 
{
"
c
o
u
n
t
"
:
 
0
}


 
 
 
 
 
 
 
 
d
e
f
 
c
o
u
n
t
e
d
_
o
p
e
n
e
r
(
r
e
q
u
e
s
t
,
 
t
i
m
e
o
u
t
=
1
8
0
)
:


 
 
 
 
 
 
 
 
 
 
 
 
c
a
l
l
s
[
"
c
o
u
n
t
"
]
 
+
=
 
1


 
 
 
 
 
 
 
 
 
 
 
 
r
e
t
u
r
n
 
s
e
l
f
.
_
o
p
e
n
e
r
(
r
e
q
u
e
s
t
,
 
t
i
m
e
o
u
t
)




 
 
 
 
 
 
 
 
r
e
s
u
m
e
d
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
c
o
u
n
t
e
d
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,
 
r
e
s
u
m
e
=
T
r
u
e
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
c
a
l
l
s
[
"
c
o
u
n
t
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
0
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
s
k
i
p
p
e
d
_
f
r
o
m
_
c
h
e
c
k
p
o
i
n
t
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
c
o
n
c
e
p
t
s
"
,
 
r
e
s
u
m
e
d
[
"
r
e
s
u
l
t
s
"
]
[
0
]
[
"
a
n
a
l
y
s
i
s
"
]
)




 
 
 
 
d
e
f
 
t
e
s
t
_
r
e
s
u
m
e
_
r
e
j
e
c
t
s
_
d
u
p
l
i
c
a
t
e
_
a
s
s
e
t
_
i
d
s
_
i
n
_
c
h
e
c
k
p
o
i
n
t
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
o
u
t
p
u
t
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
.
v
1
.
j
s
o
n
"


 
 
 
 
 
 
 
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
a
v
e
d
 
=
 
j
s
o
n
.
l
o
a
d
s
(
o
u
t
p
u
t
.
r
e
a
d
_
t
e
x
t
(
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)
)


 
 
 
 
 
 
 
 
s
a
v
e
d
[
"
r
e
s
u
l
t
s
"
]
.
a
p
p
e
n
d
(
d
i
c
t
(
s
a
v
e
d
[
"
r
e
s
u
l
t
s
"
]
[
0
]
)
)


 
 
 
 
 
 
 
 
o
u
t
p
u
t
.
w
r
i
t
e
_
t
e
x
t
(
j
s
o
n
.
d
u
m
p
s
(
s
a
v
e
d
)
,
 
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)




 
 
 
 
 
 
 
 
d
e
f
 
m
u
s
t
_
n
o
t
_
c
a
l
l
(
*
a
r
g
s
,
 
*
*
k
w
a
r
g
s
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
a
i
s
e
 
A
s
s
e
r
t
i
o
n
E
r
r
o
r
(
"
d
u
p
l
i
c
a
t
e
 
c
h
e
c
k
p
o
i
n
t
s
 
m
u
s
t
 
f
a
i
l
 
b
e
f
o
r
e
 
m
o
d
e
l
 
i
n
f
e
r
e
n
c
e
"
)




 
 
 
 
 
 
 
 
w
i
t
h
 
s
e
l
f
.
a
s
s
e
r
t
R
a
i
s
e
s
R
e
g
e
x
(
V
a
l
u
e
E
r
r
o
r
,
 
"
d
u
p
l
i
c
a
t
e
 
a
s
s
e
t
_
i
d
 
a
s
s
e
t
-
1
"
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
m
u
s
t
_
n
o
t
_
c
a
l
l
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,
 
r
e
s
u
m
e
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
)




 
 
 
 
d
e
f
 
t
e
s
t
_
h
t
t
p
_
e
r
r
o
r
_
b
o
d
y
_
i
s
_
p
r
e
s
e
r
v
e
d
_
i
n
_
c
h
e
c
k
p
o
i
n
t
_
f
o
r
_
d
i
a
g
n
o
s
i
s
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
i
m
p
o
r
t
 
i
o


 
 
 
 
 
 
 
 
i
m
p
o
r
t
 
u
r
l
l
i
b
.
e
r
r
o
r




 
 
 
 
 
 
 
 
d
e
f
 
b
a
d
_
r
e
q
u
e
s
t
(
*
a
r
g
s
,
 
*
*
k
w
a
r
g
s
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
a
i
s
e
 
u
r
l
l
i
b
.
e
r
r
o
r
.
H
T
T
P
E
r
r
o
r
(


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
u
r
l
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
/
a
p
i
/
c
h
a
t
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
c
o
d
e
=
4
0
0
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
m
s
g
=
"
B
a
d
 
R
e
q
u
e
s
t
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
h
d
r
s
=
{
}
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
f
p
=
i
o
.
B
y
t
e
s
I
O
(
b
'
{
"
e
r
r
o
r
"
:
"
i
m
a
g
e
 
e
x
c
e
e
d
s
 
s
u
p
p
o
r
t
e
d
 
d
i
m
e
n
s
i
o
n
s
"
}
'
)
,


 
 
 
 
 
 
 
 
 
 
 
 
)




 
 
 
 
 
 
 
 
r
e
s
u
l
t
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
b
a
d
_
r
e
q
u
e
s
t
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
r
e
s
u
l
t
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
f
a
i
l
e
d
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
O
l
l
a
m
a
 
H
T
T
P
 
4
0
0
"
,
 
r
e
s
u
l
t
[
"
r
e
s
u
l
t
s
"
]
[
0
]
[
"
e
r
r
o
r
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
i
m
a
g
e
 
e
x
c
e
e
d
s
 
s
u
p
p
o
r
t
e
d
 
d
i
m
e
n
s
i
o
n
s
"
,
 
r
e
s
u
l
t
[
"
r
e
s
u
l
t
s
"
]
[
0
]
[
"
e
r
r
o
r
"
]
)






 
 
 
 
d
e
f
 
t
e
s
t
_
d
e
f
a
u
l
t
_
r
e
q
u
e
s
t
_
t
i
m
e
o
u
t
_
i
s
_
u
n
b
o
u
n
d
e
d
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
o
b
s
e
r
v
e
d
_
t
i
m
e
o
u
t
s
 
=
 
[
]




 
 
 
 
 
 
 
 
d
e
f
 
c
a
p
t
u
r
e
_
t
i
m
e
o
u
t
(
r
e
q
u
e
s
t
,
 
t
i
m
e
o
u
t
=
N
o
n
e
)
:


 
 
 
 
 
 
 
 
 
 
 
 
o
b
s
e
r
v
e
d
_
t
i
m
e
o
u
t
s
.
a
p
p
e
n
d
(
t
i
m
e
o
u
t
)


 
 
 
 
 
 
 
 
 
 
 
 
r
e
t
u
r
n
 
s
e
l
f
.
_
o
p
e
n
e
r
(
r
e
q
u
e
s
t
,
 
t
i
m
e
o
u
t
)




 
 
 
 
 
 
 
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
c
a
p
t
u
r
e
_
t
i
m
e
o
u
t
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
[
N
o
n
e
]
,
 
o
b
s
e
r
v
e
d
_
t
i
m
e
o
u
t
s
)




 
 
 
 
d
e
f
 
t
e
s
t
_
p
r
o
g
r
e
s
s
_
a
n
d
_
r
e
s
o
u
r
c
e
_
r
e
p
o
r
t
_
a
r
e
_
h
u
m
a
n
_
f
r
i
e
n
d
l
y
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
p
r
o
g
r
e
s
s
 
=
 
i
o
.
S
t
r
i
n
g
I
O
(
)


 
 
 
 
 
 
 
 
w
i
t
h
 
r
e
d
i
r
e
c
t
_
s
t
d
o
u
t
(
p
r
o
g
r
e
s
s
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
e
s
u
l
t
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
,


 
 
 
 
 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
o
u
t
p
u
t
 
=
 
p
r
o
g
r
e
s
s
.
g
e
t
v
a
l
u
e
(
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
[
p
r
o
g
r
e
s
s
]
 
b
o
o
k
-
c
6
-
s
c
i
e
n
c
e
:
"
,
 
o
u
t
p
u
t
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
1
/
1
 
a
n
a
l
y
z
e
d
 
(
1
0
0
.
0
%
)
"
,
 
o
u
t
p
u
t
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
r
e
m
a
i
n
i
n
g
:
 
0
"
,
 
o
u
t
p
u
t
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
[
r
e
s
o
u
r
c
e
s
]
 
S
c
o
p
e
:
 
t
h
i
s
 
G
i
t
H
u
b
 
A
c
t
i
o
n
s
 
r
u
n
n
e
r
 
o
n
l
y
"
,
 
o
u
t
p
u
t
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
[
r
e
s
o
u
r
c
e
s
]
 
R
u
n
n
e
r
 
R
A
M
"
,
 
o
u
t
p
u
t
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
r
e
s
u
l
t
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
e
l
i
g
i
b
l
e
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
r
e
s
u
l
t
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
a
n
a
l
y
z
e
d
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
0
,
 
r
e
s
u
l
t
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
r
e
m
a
i
n
i
n
g
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
0
0
.
0
,
 
r
e
s
u
l
t
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
c
o
m
p
l
e
t
i
o
n
_
p
e
r
c
e
n
t
"
]
)




 
 
 
 
d
e
f
 
t
e
s
t
_
c
l
i
_
t
i
m
e
o
u
t
_
z
e
r
o
_
d
i
s
a
b
l
e
s
_
p
e
r
_
r
e
q
u
e
s
t
_
t
i
m
e
o
u
t
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
w
i
t
h
 
p
a
t
c
h
(
"
s
y
s
.
a
r
g
v
"
,
 
[


 
 
 
 
 
 
 
 
 
 
 
 
"
a
n
a
l
y
z
e
_
v
i
s
u
a
l
_
i
n
v
e
n
t
o
r
y
_
w
i
t
h
_
o
l
l
a
m
a
.
p
y
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
-
-
i
n
v
e
n
t
o
r
y
"
,
 
s
t
r
(
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
)
,


 
 
 
 
 
 
 
 
 
 
 
 
"
-
-
m
o
d
e
l
"
,
 
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,


 
 
 
 
 
 
 
 
 
 
 
 
"
-
-
t
i
m
e
o
u
t
"
,
 
"
0
"
,


 
 
 
 
 
 
 
 
]
)
:


 
 
 
 
 
 
 
 
 
 
 
 
w
i
t
h
 
p
a
t
c
h
(


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
"
s
c
r
i
p
t
s
.
a
n
a
l
y
z
e
_
v
i
s
u
a
l
_
i
n
v
e
n
t
o
r
y
_
w
i
t
h
_
o
l
l
a
m
a
.
r
u
n
_
a
n
a
l
y
s
i
s
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
r
e
t
u
r
n
_
v
a
l
u
e
=
{
"
s
u
m
m
a
r
y
"
:
 
{
"
a
s
s
e
t
s
_
a
n
a
l
y
z
e
d
"
:
 
0
}
}
,


 
 
 
 
 
 
 
 
 
 
 
 
)
 
a
s
 
m
o
c
k
e
d
_
r
u
n
:


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
0
,
 
m
a
i
n
(
)
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
s
N
o
n
e
(
m
o
c
k
e
d
_
r
u
n
.
c
a
l
l
_
a
r
g
s
.
k
w
a
r
g
s
[
"
t
i
m
e
o
u
t
"
]
)




 
 
 
 
d
e
f
 
t
e
s
t
_
r
e
s
u
m
e
_
c
a
n
o
n
i
c
a
l
i
z
e
s
_
l
e
g
a
c
y
_
a
s
s
e
t
_
s
o
u
r
c
e
_
i
d
e
n
t
i
t
y
_
t
o
_
i
n
v
e
n
t
o
r
y
_
s
o
u
r
c
e
(
s
e
l
f
)
:


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
 
=
 
j
s
o
n
.
l
o
a
d
s
(
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
r
e
a
d
_
t
e
x
t
(
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)
)


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
[
"
a
s
s
e
t
s
"
]
[
0
]
[
"
s
o
u
r
c
e
_
b
o
o
k
_
i
d
"
]
 
=
 
"
l
e
g
a
c
y
-
w
r
o
n
g
-
b
o
o
k
"


 
 
 
 
 
 
 
 
i
n
v
e
n
t
o
r
y
[
"
a
s
s
e
t
s
"
]
[
0
]
[
"
s
o
u
r
c
e
_
p
d
f
_
s
h
a
2
5
6
"
]
 
=
 
"
b
"
 
*
 
6
4


 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
.
w
r
i
t
e
_
t
e
x
t
(
j
s
o
n
.
d
u
m
p
s
(
i
n
v
e
n
t
o
r
y
)
,
 
e
n
c
o
d
i
n
g
=
"
u
t
f
-
8
"
)


 
 
 
 
 
 
 
 
o
u
t
p
u
t
 
=
 
s
e
l
f
.
r
o
o
t
 
/
 
"
v
i
s
u
a
l
-
a
n
a
l
y
s
i
s
.
v
1
.
j
s
o
n
"




 
 
 
 
 
 
 
 
w
i
t
h
 
r
e
d
i
r
e
c
t
_
s
t
d
o
u
t
(
i
o
.
S
t
r
i
n
g
I
O
(
)
)
 
a
s
 
p
r
o
g
r
e
s
s
:


 
 
 
 
 
 
 
 
 
 
 
 
r
e
s
u
l
t
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
s
e
l
f
.
_
o
p
e
n
e
r
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,


 
 
 
 
 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
a
v
e
d
 
=
 
r
e
s
u
l
t
[
"
r
e
s
u
l
t
s
"
]
[
0
]


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
"
b
o
o
k
-
c
6
-
s
c
i
e
n
c
e
"
,
 
s
a
v
e
d
[
"
s
o
u
r
c
e
_
b
o
o
k
_
i
d
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
"
a
"
 
*
 
6
4
,
 
s
a
v
e
d
[
"
s
o
u
r
c
e
_
p
d
f
_
s
h
a
2
5
6
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
r
e
s
u
l
t
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
a
n
a
l
y
z
e
d
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
[
"
a
s
s
e
t
-
1
"
]
,
 
r
e
s
u
l
t
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
p
r
o
c
e
s
s
e
d
_
i
d
s
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
I
n
(
"
S
O
U
R
C
E
_
I
D
E
N
T
I
T
Y
_
N
O
R
M
A
L
I
Z
E
D
"
,
 
p
r
o
g
r
e
s
s
.
g
e
t
v
a
l
u
e
(
)
)




 
 
 
 
 
 
 
 
d
e
f
 
m
u
s
t
_
n
o
t
_
c
a
l
l
(
*
a
r
g
s
,
 
*
*
k
w
a
r
g
s
)
:


 
 
 
 
 
 
 
 
 
 
 
 
r
a
i
s
e
 
A
s
s
e
r
t
i
o
n
E
r
r
o
r
(
"
a
 
c
a
n
o
n
i
c
a
l
i
z
e
d
 
m
a
t
c
h
i
n
g
 
c
h
e
c
k
p
o
i
n
t
 
m
u
s
t
 
b
e
 
r
e
u
s
e
d
"
)




 
 
 
 
 
 
 
 
r
e
s
u
m
e
d
 
=
 
r
u
n
_
a
n
a
l
y
s
i
s
(


 
 
 
 
 
 
 
 
 
 
 
 
s
e
l
f
.
i
n
v
e
n
t
o
r
y
_
p
a
t
h
,
 
e
n
d
p
o
i
n
t
=
"
h
t
t
p
:
/
/
1
2
7
.
0
.
0
.
1
:
1
1
4
3
4
"
,


 
 
 
 
 
 
 
 
 
 
 
 
m
o
d
e
l
=
"
q
w
e
n
2
.
5
v
l
:
3
b
"
,
 
m
a
x
_
a
s
s
e
t
s
=
1
,
 
i
n
c
l
u
d
e
_
p
a
g
e
_
p
r
e
v
i
e
w
s
=
T
r
u
e
,


 
 
 
 
 
 
 
 
 
 
 
 
o
p
e
n
e
r
=
m
u
s
t
_
n
o
t
_
c
a
l
l
,
 
o
u
t
p
u
t
_
p
a
t
h
=
o
u
t
p
u
t
,
 
r
e
s
u
m
e
=
T
r
u
e
,


 
 
 
 
 
 
 
 
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
1
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
s
k
i
p
p
e
d
_
f
r
o
m
_
c
h
e
c
k
p
o
i
n
t
"
]
)


 
 
 
 
 
 
 
 
s
e
l
f
.
a
s
s
e
r
t
E
q
u
a
l
(
0
,
 
r
e
s
u
m
e
d
[
"
s
u
m
m
a
r
y
"
]
[
"
a
s
s
e
t
s
_
p
r
o
c
e
s
s
e
d
_
t
h
i
s
_
r
u
n
"
]
)






i
f
 
_
_
n
a
m
e
_
_
 
=
=
 
"
_
_
m
a
i
n
_
_
"
:


 
 
 
 
u
n
i
t
t
e
s
t
.
m
a
i
n
(
)

