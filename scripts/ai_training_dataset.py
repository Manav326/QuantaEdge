#
!
/
u
s
r
/
b
i
n
/
e
n
v
 
p
y
t
h
o
n
3


"
"
"
G
e
n
e
r
a
t
e
,
 
d
e
d
u
p
l
i
c
a
t
e
,
 
s
p
l
i
t
 
a
n
d
 
v
a
l
i
d
a
t
e
 
Q
u
a
n
t
a
E
d
g
e
 
A
I
 
t
u
t
o
r
 
t
r
a
i
n
i
n
g
 
d
a
t
a
.




U
s
e
s
 
o
n
l
y
 
t
h
e
 
P
y
t
h
o
 if not relative.parts or relative.parts[0] != "data" or len(relative.parts) < 2 or relative.parts[1] != "ai-training":
  raise ValueError("Generated AI training datasets may only be committed under data/ai-training/.")
 helper=repo_root/"scripts"/"persist_textbook_pipeline_state.py"
 if not helper.is_file():
  raise FileNotFoundError(f"Isolated textbook state helper is missing: {helper}")
 subprocess.run(
  [sys.executable,str(helper),"commit","--repo-root",str(repo_root),
   "--message","data(ai): save generated QuantaEdge AI training data",
   "--paths",relative.as_posix()],
  cwd=repo_root,check=True,
 )
 print(f"Committed dataset to automation/textbook-pipeline-state: {relative.as_posix()}")
.
 
S
o
u
r
c
e
 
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
 
b
u
n
d
l
e
s
 
s
t
a
y
 
l
o
c
a
l
/
p
r
i
v
a
t
e
.


G
e
n
e
r
a
t
e
d
 
e
x
a
m
p
l
e
s
 
a
r
e
 
o
r
i
g
i
n
a
l
 
d
r
a
f
t
s
;
 
t
h
i
s
 
t
o
o
l
 
n
e
v
e
r
 
m
a
r
k
s
 
t
h
e
m
 
h
u
m
a
n
-
a
p
p
r
o
v
e
d
.


"
"
"


f
r
o
m
 
_
_
f
u
t
u
r
e
_
_
 
i
m
p
o
r
t
 
a
n
n
o
t
a
t
i
o
n
s


i
m
p
o
r
t
 
a
r
g
p
a
r
s
e
,
 
d
i
 g=sub.add_parser("generate"); g.add_argument("--input-dir",type=Path,default=Path("private-review")); g.add_argument("--output",type=Path,default=Path("data/ai-training/generated/drafts.jsonl")); g.add_argument("--target",type=int,default=25000); g.add_argument("--batch-size",type=int,default=5); g.add_argument("--max-api-calls",type=int,default=5000); g.add_argument("--provider",choices=("ollama","openai-compatible"),default=os.getenv("QUANTAEDGE_TRAINING_PROVIDER","ollama")); g.add_argument("--endpoint",default=""); g.add_argument("--model",default=""); g.add_argument("--generate",action="store_true"); g.add_argument("--confirm-external-processing",action="store_true"); g.add_argument("--commit-and-push",action="store_true",help="persist only the generated JSONL file to automation/textbook-pipeline-state after generation"); g.set_defaults(func=cmd_generate)
f
l
i
b
,
 
h
a
s
h
l
i
b
,
 
j
s
o
n
,
 
o
s
,
 
r
e
,
 
s
u
b
p
r
o
c
e
s
s
,
 
s
y
s
,
 
t
i
m
e
,
 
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
,
 
u
r
l
l
i
b
.
p
a
r
s
e
,
 
u
r
l
l
i
b
.
r
e
q
u
e
s
t


f
r
o
m
 
c
o
l
l
e
c
t
i
o
n
s
 
i
m
p
o
r
t
 
d
e
f
a
u
l
t
d
i
c
t


f
r
o
m
 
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
 
t
y
p
i
n
g
 
i
m
p
o
r
t
 
A
n
y




C
L
A
S
S
E
S
 
=
 
{
"
6
"
,
 
"
7
"
,
 
"
8
"
}


S
U
B
J
E
C
T
S
 
=
 
{
"
m
a
t
h
s
"
,
 
"
s
c
i
e
n
c
e
"
}


L
A
N
G
U
A
G
E
S
 
=
 
{
"
h
i
"
,
 
"
e
n
"
}


T
Y
P
E
S
 
=
 
{
"
c
o
n
c
e
p
t
_
e
x
p
l
a
n
a
t
i
o
n
"
,
 
"
w
o
r
k
e
d
_
e
x
a
m
p
l
e
"
,
 
"
v
e
r
i
f
i
e
d
_
q
u
e
s
t
i
o
n
"
,
 
"
t
u
t
o
r
_
d
i
a
l
o
g
u
e
"
,
 
"
m
i
s
c
o
n
c
e
p
t
i
o
n
"
,
 
"
p
r
a
c
t
i
c
e
_
g
e
n
e
r
a
t
i
o
n
"
,
 
"
s
c
i
e
n
c
e
_
a
c
t
i
v
i
t
y
"
,
 
"
b
i
l
i
n
g
u
a
l
_
t
e
r
m
i
n
o
l
o
g
y
"
}


P
L
A
C
E
H
O
L
D
E
R
 
=
 
{
"
"
,
 
"
u
n
k
n
o
w
n
"
,
 
"
u
n
v
e
r
i
f
i
e
d
"
,
 
"
c
u
r
r
e
n
t
"
,
 
"
n
/
a
"
,
 
"
n
o
t
 
s
p
e
c
i
f
i
e
d
"
}


S
Y
S
T
E
M
S
 
=
 
{


 
"
h
i
"
:
 
"
त
ु
म
 
ब
ि
ह
ा
र
 
ब
ो
र
्
ड
 
क
क
्
ष
ा
 
6
–
8
 
क
े
 
ल
ि
ए
 
ए
क
 
ध
ै
र
्
य
व
ा
न
 
श
ि
क
्
ष
क
 
ह
ो
।
 
स
र
ल
,
 
स
्
व
ा
भ
ा
व
ि
क
 
ह
ि
ं
द
ी
 
म
े
ं
 
स
म
झ
ा
ओ
।
 
छ
ा
त
्
र
 
क
ी
 
उ
म
्
र
 
क
े
 
अ
न
ु
क
ू
ल
 
र
ह
ो
,
 
ग
ल
त
 
ध
ा
र
ण
ा
 
क
ो
 
स
म
्
म
ा
न
प
ू
र
्
व
क
 
स
ु
ध
ा
र
ो
,
 
औ
र
 
ग
ण
ि
त
/
व
ि
ज
्
ञ
ा
न
 
म
े
ं
 
त
थ
्
य
 
व
 
ग
ण
न
ा
 
स
ह
ी
 
र
ख
ो
।
 
स
्
र
ो
त
 
क
ा
 
प
ा
ठ
 
ज
्
य
ो
ं
 
क
ा
 
त
्
य
ो
ं
 
न
 
द
ो
ह
र
ा
ओ
;
 
अ
प
न
े
 
श
ब
्
द
ो
ं
 
म
े
ं
 
म
ौ
ल
ि
क
 
श
ि
क
्
ष
ण
 
स
ा
म
ग
्
र
ी
 
ब
न
ा
ओ
।
"
,


 
"
e
n
"
:
 
"
Y
o
u
 
a
r
e
 
a
 
p
a
t
i
e
n
t
 
B
i
h
a
r
 
B
o
a
r
d
 
t
e
a
c
h
e
r
 
f
o
r
 
C
l
a
s
s
e
s
 
6
–
8
.
 
E
x
p
l
a
i
n
 
i
n
 
a
g
e
-
a
p
p
r
o
p
r
i
a
t
e
,
 
c
l
e
a
r
 
E
n
g
l
i
s
h
.
 
C
o
r
r
e
c
t
 
m
i
s
c
o
n
c
e
p
t
i
o
n
s
 
r
e
s
p
e
c
t
f
u
l
l
y
 
a
n
d
 
e
n
s
u
r
e
 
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
 
f
a
c
t
s
 
a
n
d
 
c
a
l
c
u
l
a
t
i
o
n
s
 
a
r
e
 
a
c
c
u
r
a
t
e
.
 
C
r
e
a
t
e
 
o
r
i
g
i
n
a
l
 
t
e
a
c
h
i
n
g
 
m
a
t
e
r
i
a
l
 
i
n
 
y
o
u
r
 
o
w
n
 
w
o
r
d
s
;
 
d
o
 
n
o
t
 
r
e
p
r
o
d
u
c
e
 
s
o
u
r
c
e
 
p
a
s
s
a
g
e
s
.
"


}


d
e
f
 
s
h
a
(
t
e
x
t
:
 
s
t
r
)
 
-
>
 
s
t
r
:


 
r
e
t
u
r
n
 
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
t
e
x
t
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


d
e
f
 
n
o
r
m
(
t
e
x
t
:
 
s
t
r
)
 
-
>
 
s
t
r
:


 
t
e
x
t
 
=
 
t
e
x
t
.
c
a
s
e
f
o
l
d
(
)
.
r
e
p
l
a
c
e
(
"
’
"
,
 
"
'
"
)
.
r
e
p
l
a
c
e
(
"
–
"
,
 
"
-
"
)
.
r
e
p
l
a
c
e
(
"
—
"
,
 
"
-
"
)


 
r
e
t
u
r
n
 
r
e
.
s
u
b
(
r
"
\
s
+
"
,
 
"
 
"
,
 
r
e
.
s
u
b
(
r
"
[
^
\
w
\
s
\
u
0
9
0
0
-
\
u
0
9
7
f
]
"
,
 
"
 
"
,
 
t
e
x
t
,
 
f
l
a
g
s
=
r
e
.
U
N
I
C
O
D
E
)
)
.
s
t
r
i
p
(
)


d
e
f
 
l
o
a
d
_
j
s
o
n
(
p
a
t
h
:
 
P
a
t
h
)
 
-
>
 
A
n
y
:


 
w
i
t
h
 
p
a
t
h
.
o
p
e
n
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
 
a
s
 
f
:
 
r
e
t
u
r
n
 
j
s
o
n
.
l
o
a
d
(
f
)


d
e
f
 
w
r
i
t
e
_
j
s
o
n
l
(
p
a
t
h
:
 
P
a
t
h
,
 
r
o
w
s
:
 
l
i
s
t
[
d
i
c
t
[
s
t
r
,
 
A
n
y
]
]
)
 
-
>
 
N
o
n
e
:


 
p
a
t
h
.
p
a
r
e
n
t
.
m
k
d
i
r
(
p
a
r
e
n
t
s
=
T
r
u
e
,
 
e
x
i
s
t
_
o
k
=
T
r
u
e
)


 
t
m
p
 
=
 
p
a
t
h
.
w
i
t
h
_
s
u
f
f
i
x
(
p
a
t
h
.
s
u
f
f
i
x
 
+
 
"
.
t
m
p
"
)


 
w
i
t
h
 
t
m
p
.
o
p
e
n
(
"
w
"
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
,
 
n
e
w
l
i
n
e
=
"
\
n
"
)
 
a
s
 
f
:


 
 
f
o
r
 
r
o
w
 
i
n
 
r
o
w
s
:
 
f
.
w
r
i
t
e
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
r
o
w
,
 
e
n
s
u
r
e
_
a
s
c
i
i
=
F
a
l
s
e
,
 
s
o
r
t
_
k
e
y
s
=
T
r
u
e
)
 
+
 
"
\
n
"
)


 
t
m
p
.
r
e
p
l
a
c
e
(
p
a
t
h
)


d
e
f
 
r
e
a
d
_
j
s
o
n
l
(
p
a
t
h
:
 
P
a
t
h
)
 
-
>
 
l
i
s
t
[
d
i
c
t
[
s
t
r
,
 
A
n
y
]
]
:


 
r
o
w
s
=
[
]


 
w
i
t
h
 
p
a
t
h
.
o
p
e
n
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
 
a
s
 
f
:


 
 
f
o
r
 
n
,
l
i
n
e
 
i
n
 
e
n
u
m
e
r
a
t
e
(
f
,
1
)
:


 
 
 
i
f
 
n
o
t
 
l
i
n
e
.
s
t
r
i
p
(
)
:
 
c
o
n
t
i
n
u
e


 
 
 
t
r
y
:
 
r
o
w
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
l
i
n
e
)


 
 
 
e
x
c
e
p
t
 
j
s
o
n
.
J
S
O
N
D
e
c
o
d
e
E
r
r
o
r
 
a
s
 
e
:
 
r
a
i
s
e
 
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
(
f
"
{
p
a
t
h
}
:
{
n
}
:
 
i
n
v
a
l
i
d
 
J
S
O
N
:
 
{
e
}
"
)
 
f
r
o
m
 
e


 
 
 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
r
o
w
,
d
i
c
t
)
:
 
r
a
i
s
e
 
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
(
f
"
{
p
a
t
h
}
:
{
n
}
:
 
r
e
c
o
r
d
 
m
u
s
t
 
b
e
 
a
n
 
o
b
j
e
c
t
"
)


 
 
 
r
o
w
s
.
a
p
p
e
n
d
(
r
o
w
)


 
r
e
t
u
r
n
 
r
o
w
s


d
e
f
 
c
h
e
c
k
_
s
o
u
r
c
e
(
b
u
n
d
l
e
:
 
A
n
y
,
 
p
a
t
h
:
 
P
a
t
h
)
 
-
>
 
d
i
c
t
[
s
t
r
,
 
A
n
y
]
:


 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
b
u
n
d
l
e
,
d
i
c
t
)
 
o
r
 
b
u
n
d
l
e
.
g
e
t
(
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
)
 
!
=
 
1
 
o
r
 
b
u
n
d
l
e
.
g
e
t
(
"
b
u
n
d
l
e
_
s
t
a
t
u
s
"
)
 
!
=
 
"
D
R
A
F
T
_
E
X
T
R
A
C
T
I
O
N
_
O
N
L
Y
"
:


 
 
r
a
i
s
e
 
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
(
f
"
{
p
a
t
h
}
:
 
e
x
p
e
c
t
e
d
 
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
 
1
 
D
R
A
F
T
_
E
X
T
R
A
C
T
I
O
N
_
O
N
L
Y
 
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
 
b
u
n
d
l
e
"
)


 
c
=
b
u
n
d
l
e
.
g
e
t
(
"
c
u
r
r
i
c
u
l
u
m
"
,
{
}
)
;
 
s
=
b
u
n
d
l
e
.
g
e
t
(
"
s
o
u
r
c
e
"
,
{
}
)


 
c
l
s
=
s
t
r
(
c
.
g
e
t
(
"
c
l
a
s
s
_
c
o
d
e
"
,
"
"
)
)
;
 
s
u
b
=
s
t
r
(
c
.
g
e
t
(
"
s
u
b
j
e
c
t
_
c
o
d
e
"
,
"
"
)
)


 
i
f
 
c
l
s
 
n
o
t
 
i
n
 
C
L
A
S
S
E
S
 
o
r
 
s
u
b
 
n
o
t
 
i
n
 
S
U
B
J
E
C
T
S
:
 
r
a
i
s
e
 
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
(
f
"
{
p
a
t
h
}
:
 
u
n
s
u
p
p
o
r
t
e
d
 
c
l
a
s
s
/
s
u
b
j
e
c
t
"
)


 
i
f
 
n
o
t
 
s
t
r
(
s
.
g
e
t
(
"
u
r
l
"
,
"
"
)
)
.
s
t
a
r
t
s
w
i
t
h
(
"
h
t
t
p
s
:
/
/
"
)
:
 
r
a
i
s
e
 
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
(
f
"
{
p
a
t
h
}
:
 
s
o
u
r
c
e
 
U
R
L
 
m
u
s
t
 
b
e
 
H
T
T
P
S
"
)


 
i
f
 
s
t
r
(
s
.
g
e
t
(
"
e
d
i
t
i
o
n
"
,
"
"
)
)
.
s
t
r
i
p
(
)
.
c
a
s
e
f
o
l
d
(
)
 
i
n
 
P
L
A
C
E
H
O
L
D
E
R
:
 
r
a
i
s
e
 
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
(
f
"
{
p
a
t
h
}
:
 
s
o
u
r
c
e
 
e
d
i
t
i
o
n
 
i
s
 
n
o
t
 
v
e
r
i
f
i
e
d
"
)


 
i
f
 
n
o
t
 
r
e
.
f
u
l
l
m
a
t
c
h
(
r
"
[
0
-
9
a
-
f
A
-
F
]
{
6
4
}
"
,
s
t
r
(
s
.
g
e
t
(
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
,
"
"
)
)
)
:
 
r
a
i
s
e
 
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
(
f
"
{
p
a
t
h
}
:
 
m
i
s
s
i
n
g
 
P
D
F
 
S
H
A
-
2
5
6
"
)


 
c
h
a
p
t
e
r
s
=
b
u
n
d
l
e
.
g
e
t
(
"
c
h
a
p
t
e
r
_
m
a
p
"
)
;
 
p
a
g
e
s
=
b
u
n
d
l
e
.
g
e
t
(
"
p
a
g
e
s
"
)


 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
c
h
a
p
t
e
r
s
,
l
i
s
t
)
 
o
r
 
n
o
t
 
c
h
a
p
t
e
r
s
 
o
r
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
p
a
g
e
s
,
l
i
s
t
)
 
o
r
 
n
o
t
 
p
a
g
e
s
:
 
r
a
i
s
e
 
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
(
f
"
{
p
a
t
h
}
:
 
c
h
a
p
t
e
r
_
m
a
p
/
p
a
g
e
s
 
m
i
s
s
i
n
g
"
)


 
p
a
g
e
_
b
y
_
c
h
a
p
t
e
r
=
d
e
f
a
u
l
t
d
i
c
t
(
l
i
s
t
)


 
v
a
l
i
d
_
c
h
a
p
t
e
r
s
=
{
}


 
f
o
r
 
c
h
 
i
n
 
c
h
a
p
t
e
r
s
:


 
 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
c
h
,
d
i
c
t
)
:
 
c
o
n
t
i
n
u
e


 
 
c
o
d
e
=
s
t
r
(
c
h
.
g
e
t
(
"
c
o
d
e
"
,
"
"
)
)
.
s
t
r
i
p
(
)
;
 
t
i
t
l
e
=
s
t
r
(
c
h
.
g
e
t
(
"
t
i
t
l
e
"
,
"
"
)
)
.
s
t
r
i
p
(
)


 
 
i
f
 
n
o
t
 
c
o
d
e
 
o
r
 
n
o
t
 
t
i
t
l
e
:
 
c
o
n
t
i
n
u
e


 
 
v
a
l
i
d
_
c
h
a
p
t
e
r
s
[
c
o
d
e
]
=
c
h


 
f
o
r
 
p
 
i
n
 
p
a
g
e
s
:


 
 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
p
,
d
i
c
t
)
 
o
r
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
p
.
g
e
t
(
"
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
)
,
i
n
t
)
:
 
c
o
n
t
i
n
u
e


 
 
c
o
d
e
=
p
.
g
e
t
(
"
c
h
a
p
t
e
r
_
c
o
d
e
"
)
;
 
t
e
x
t
=
s
t
r
(
p
.
g
e
t
(
"
t
e
x
t
"
,
"
"
)
)
.
s
t
r
i
p
(
)


 
 
i
f
 
c
o
d
e
 
i
n
 
v
a
l
i
d
_
c
h
a
p
t
e
r
s
 
a
n
d
 
l
e
n
(
t
e
x
t
)
>
=
4
0
:
 
p
a
g
e
_
b
y
_
c
h
a
p
t
e
r
[
c
o
d
e
]
.
a
p
p
e
n
d
(
p
)


 
u
s
a
b
l
e
=
[
{
"
c
o
d
e
"
:
c
o
d
e
,
"
t
i
t
l
e
"
:
c
h
.
g
e
t
(
"
t
i
t
l
e
"
)
,
"
p
a
g
e
s
"
:
p
a
g
e
_
b
y
_
c
h
a
p
t
e
r
.
g
e
t
(
c
o
d
e
,
[
]
)
}
 
f
o
r
 
c
o
d
e
,
c
h
 
i
n
 
v
a
l
i
d
_
c
h
a
p
t
e
r
s
.
i
t
e
m
s
(
)
 
i
f
 
p
a
g
e
_
b
y
_
c
h
a
p
t
e
r
.
g
e
t
(
c
o
d
e
)
]


 
i
f
 
n
o
t
 
u
s
a
b
l
e
:
 
r
a
i
s
e
 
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
(
f
"
{
p
a
t
h
}
:
 
n
o
 
m
a
p
p
e
d
 
c
h
a
p
t
e
r
s
 
h
a
v
e
 
u
s
a
b
l
e
 
e
x
t
r
a
c
t
e
d
 
t
e
x
t
"
)


 
r
e
t
u
r
n
 
{
"
p
a
t
h
"
:
s
t
r
(
p
a
t
h
)
,
"
c
l
a
s
s
_
c
o
d
e
"
:
c
l
s
,
"
s
u
b
j
e
c
t
_
c
o
d
e
"
:
s
u
b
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
s
,
"
c
u
r
r
i
c
u
l
u
m
"
:
c
,
"
c
h
a
p
t
e
r
s
"
:
u
s
a
b
l
e
}


d
e
f
 
r
e
q
u
e
s
t
_
e
x
a
m
p
l
e
s
(
c
o
n
t
e
x
t
:
 
d
i
c
t
[
s
t
r
,
A
n
y
]
,
 
l
a
n
g
u
a
g
e
:
 
s
t
r
,
 
b
a
t
c
h
:
 
i
n
t
,
 
m
o
d
e
l
:
 
s
t
r
,
 
b
a
s
e
_
u
r
l
:
 
s
t
r
,
 
a
p
i
_
k
e
y
:
 
s
t
r
,
 
p
r
o
v
i
d
e
r
:
 
s
t
r
 
=
 
"
o
l
l
a
m
a
"
)
 
-
>
 
l
i
s
t
[
d
i
c
t
[
s
t
r
,
A
n
y
]
]
:


 
c
h
=
c
o
n
t
e
x
t
[
"
c
h
a
p
t
e
r
"
]
;
 
s
r
c
=
c
o
n
t
e
x
t
[
"
s
o
u
r
c
e
"
]
;
 
c
u
r
=
c
o
n
t
e
x
t
[
"
c
u
r
r
i
c
u
l
u
m
"
]


 
a
l
l
_
p
a
g
e
s
=
c
h
[
"
p
a
g
e
s
"
]


 
i
f
 
l
e
n
(
a
l
l
_
p
a
g
e
s
)
 
>
 
6
:


 
 
s
e
l
e
c
t
e
d
_
i
n
d
i
c
e
s
=
s
o
r
t
e
d
(
s
e
t
(
r
o
u
n
d
(
i
*
(
l
e
n
(
a
l
l
_
p
a
g
e
s
)
-
1
)
/
5
)
 
f
o
r
 
i
 
i
n
 
r
a
n
g
e
(
6
)
)
)


 
 
c
o
n
t
e
x
t
_
p
a
g
e
s
=
[
a
l
l
_
p
a
g
e
s
[
i
]
 
f
o
r
 
i
 
i
n
 
s
e
l
e
c
t
e
d
_
i
n
d
i
c
e
s
]


 
e
l
s
e
:


 
 
c
o
n
t
e
x
t
_
p
a
g
e
s
=
a
l
l
_
p
a
g
e
s


 
c
o
n
t
e
x
t
[
"
c
o
n
t
e
x
t
_
p
a
g
e
s
"
]
=
[
p
[
"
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
]
 
f
o
r
 
p
 
i
n
 
c
o
n
t
e
x
t
_
p
a
g
e
s
]


 
p
a
g
e
_
t
e
x
t
=
"
\
\
n
\
\
n
"
.
j
o
i
n
(
f
"
P
D
F
 
p
a
g
e
 
{
p
[
'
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
'
]
}
:
\
\
n
{
s
t
r
(
p
[
'
t
e
x
t
'
]
)
[
:
2
2
0
0
]
}
"
 
f
o
r
 
p
 
i
n
 
c
o
n
t
e
x
t
_
p
a
g
e
s
)


 
a
l
l
o
w
e
d
=
"
,
 
"
.
j
o
i
n
(
s
o
r
t
e
d
(
T
Y
P
E
S
)
)


 
p
r
o
m
p
t
 
=
 
f
"
"
"
C
r
e
a
t
e
 
e
x
a
c
t
l
y
 
{
b
a
t
c
h
}
 
D
I
S
T
I
N
C
T
 
o
r
i
g
i
n
a
l
 
e
d
u
c
a
t
i
o
n
a
l
 
A
I
-
t
u
t
o
r
 
t
r
a
i
n
i
n
g
 
e
x
a
m
p
l
e
s
 
b
a
s
e
d
 
o
n
 
t
h
i
s
 
c
u
r
r
i
c
u
l
u
m
 
c
o
n
t
e
x
t
.
 
R
e
t
u
r
n
 
O
N
L
Y
 
a
 
J
S
O
N
 
o
b
j
e
c
t
 
w
i
t
h
 
a
n
 
e
x
a
m
p
l
e
s
 
a
r
r
a
y
.
 
E
v
e
r
y
 
i
t
e
m
 
m
u
s
t
 
h
a
v
e
 
k
e
y
s
:
 
e
x
a
m
p
l
e
_
t
y
p
e
,
 
s
t
u
d
e
n
t
_
m
e
s
s
a
g
e
,
 
a
s
s
i
s
t
a
n
t
_
m
e
s
s
a
g
e
,
 
s
o
u
r
c
e
_
p
a
g
e
s
.
 
e
x
a
m
p
l
e
_
t
y
p
e
 
m
u
s
t
 
b
e
 
o
n
e
 
o
f
:
 
{
a
l
l
o
w
e
d
}
.
 
E
a
c
h
 
s
t
u
d
e
n
t
_
m
e
s
s
a
g
e
 
a
n
d
 
a
s
s
i
s
t
a
n
t
_
m
e
s
s
a
g
e
 
m
u
s
t
 
b
e
 
n
o
n
-
e
m
p
t
y
.
 
U
s
e
 
l
a
n
g
u
a
g
e
 
{
l
a
n
g
u
a
g
e
}
 
t
h
r
o
u
g
h
o
u
t
.
 
M
i
x
 
u
s
e
f
u
l
 
t
y
p
e
s
;
 
i
n
c
l
u
d
e
 
s
t
e
p
w
i
s
e
 
t
e
a
c
h
i
n
g
 
a
n
d
 
f
e
e
d
b
a
c
k
,
 
n
o
t
 
j
u
s
t
 
q
u
i
z
-
a
n
s
w
e
r
 
p
a
i
r
s
.
 
F
o
r
 
m
a
t
h
s
,
 
i
n
d
e
p
e
n
d
e
n
t
l
y
 
c
a
l
c
u
l
a
t
e
 
a
n
d
 
e
x
p
l
a
i
n
.
 
F
o
r
 
s
c
i
e
n
c
e
,
 
a
v
o
i
d
 
u
n
s
u
p
p
o
r
t
e
d
 
c
l
a
i
m
s
.
 
C
r
e
a
t
e
 
n
e
w
 
e
x
a
m
p
l
e
s
 
i
n
 
y
o
u
r
 
o
w
n
 
w
o
r
d
s
;
 
n
e
v
e
r
 
c
o
p
y
 
s
o
u
r
c
e
 
w
o
r
d
i
n
g
 
o
r
 
r
e
p
r
o
d
u
c
e
 
a
 
f
u
l
l
 
t
e
x
t
b
o
o
k
 
q
u
e
s
t
i
o
n
.
 
s
o
u
r
c
e
_
p
a
g
e
s
 
m
u
s
t
 
b
e
 
a
 
l
i
s
t
 
o
f
 
1
-
b
a
s
e
d
 
P
D
F
 
p
a
g
e
 
n
u
m
b
e
r
s
 
f
r
o
m
 
t
h
e
 
c
o
n
t
e
x
t
 
t
h
a
t
 
a
c
t
u
a
l
l
y
 
s
u
p
p
o
r
t
 
t
h
e
 
e
x
a
m
p
l
e
.
 
D
o
 
n
o
t
 
m
a
k
e
 
u
p
 
c
u
r
r
i
c
u
l
u
m
 
f
a
c
t
s
 
o
u
t
s
i
d
e
 
t
h
e
 
p
r
o
v
i
d
e
d
 
c
o
n
t
e
x
t
.
 
I
f
 
c
o
n
t
e
x
t
 
i
s
 
i
n
s
u
f
f
i
c
i
e
n
t
,
 
c
r
e
a
t
e
 
a
 
b
a
s
i
c
 
c
o
n
c
e
p
t
u
a
l
 
q
u
e
s
t
i
o
n
 
o
n
l
y
 
w
h
e
n
 
s
u
p
p
o
r
t
e
d
;
 
d
o
 
n
o
t
 
h
a
l
l
u
c
i
n
a
t
e
.


C
u
r
r
i
c
u
l
u
m
:
 
B
i
h
a
r
 
B
o
a
r
d
,
 
C
l
a
s
s
 
{
c
u
r
[
'
c
l
a
s
s
_
c
o
d
e
'
]
}
,
 
s
u
b
j
e
c
t
 
{
c
u
r
[
'
s
u
b
j
e
c
t
_
c
o
d
e
'
]
}
,
 
c
h
a
p
t
e
r
 
{
c
h
[
'
t
i
t
l
e
'
]
}
 
(
{
c
h
[
'
c
o
d
e
'
]
}
)
.


S
o
u
r
c
e
:
 
{
s
r
c
[
'
t
i
t
l
e
'
]
}
,
 
e
d
i
t
i
o
n
 
{
s
r
c
[
'
e
d
i
t
i
o
n
'
]
}
.


C
o
n
t
e
x
t
:


{
p
a
g
e
_
t
e
x
t
}
"
"
"




 
m
e
s
s
a
g
e
s
=
[
{
"
r
o
l
e
"
:
"
s
y
s
t
e
m
"
,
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
S
Y
S
T
E
M
S
[
l
a
n
g
u
a
g
e
]
}
,
{
"
r
o
l
e
"
:
"
u
s
e
r
"
,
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
p
r
o
m
p
t
+
"
\
n
R
e
t
u
r
n
 
a
 
J
S
O
N
 
o
b
j
e
c
t
 
w
i
t
h
 
o
n
e
 
k
e
y
 
n
a
m
e
d
 
e
x
a
m
p
l
e
s
 
w
h
o
s
e
 
v
a
l
u
e
 
i
s
 
t
h
e
 
a
r
r
a
y
.
"
}
]


 
i
f
 
p
r
o
v
i
d
e
r
 
=
=
 
"
o
l
l
a
m
a
"
:


 
 
p
a
r
s
e
d
_
u
r
l
=
u
r
l
l
i
b
.
p
a
r
s
e
.
u
r
l
p
a
r
s
e
(
b
a
s
e
_
u
r
l
)


 
 
i
f
 
p
a
r
s
e
d
_
u
r
l
.
s
c
h
e
m
e
 
!
=
 
"
h
t
t
p
"
 
o
r
 
p
a
r
s
e
d
_
u
r
l
.
h
o
s
t
n
a
m
e
 
n
o
t
 
i
n
 
{
"
l
o
c
a
l
h
o
s
t
"
,
"
1
2
7
.
0
.
0
.
1
"
,
"
:
:
1
"
}
 
o
r
 
p
a
r
s
e
d
_
u
r
l
.
u
s
e
r
n
a
m
e
 
o
r
 
p
a
r
s
e
d
_
u
r
l
.
p
a
s
s
w
o
r
d
:


 
 
 
r
a
i
s
e
 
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
(
"
O
l
l
a
m
a
 
g
e
n
e
r
a
t
i
o
n
 
m
u
s
t
 
u
s
e
 
u
n
a
u
t
h
e
n
t
i
c
a
t
e
d
 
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
.
"
)


 
 
u
r
l
=
b
a
s
e
_
u
r
l
.
r
s
t
r
i
p
(
"
/
"
)
+
"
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


 
 
b
o
d
y
=
{
"
m
o
d
e
l
"
:
m
o
d
e
l
,
"
s
t
r
e
a
m
"
:
F
a
l
s
e
,
"
f
o
r
m
a
t
"
:
"
j
s
o
n
"
,
"
o
p
t
i
o
n
s
"
:
{
"
t
e
m
p
e
r
a
t
u
r
e
"
:
0
.
3
5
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
:
8
1
9
2
,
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
:
2
0
4
8
}
,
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
:
m
e
s
s
a
g
e
s
}


 
 
h
e
a
d
e
r
s
=
{
"
C
o
n
t
e
n
t
-
T
y
p
e
"
:
"
a
p
p
l
i
c
a
t
i
o
n
/
j
s
o
n
"
}


 
e
l
i
f
 
p
r
o
v
i
d
e
r
 
=
=
 
"
o
p
e
n
a
i
-
c
o
m
p
a
t
i
b
l
e
"
:


 
 
u
r
l
=
b
a
s
e
_
u
r
l
.
r
s
t
r
i
p
(
"
/
"
)
+
"
/
v
1
/
c
h
a
t
/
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
s
"


 
 
b
o
d
y
=
{
"
m
o
d
e
l
"
:
m
o
d
e
l
,
"
t
e
m
p
e
r
a
t
u
r
e
"
:
0
.
3
5
,
"
m
a
x
_
t
o
k
e
n
s
"
:
2
0
4
8
,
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
:
m
e
s
s
a
g
e
s
,
"
r
e
s
p
o
n
s
e
_
f
o
r
m
a
t
"
:
{
"
t
y
p
e
"
:
"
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
"
}
}


 
 
h
e
a
d
e
r
s
=
{
"
C
o
n
t
e
n
t
-
T
y
p
e
"
:
"
a
p
p
l
i
c
a
t
i
o
n
/
j
s
o
n
"
}


 
 
i
f
 
a
p
i
_
k
e
y
:
 
h
e
a
d
e
r
s
[
"
A
u
t
h
o
r
i
z
a
t
i
o
n
"
]
=
"
B
e
a
r
e
r
 
"
+
a
p
i
_
k
e
y


 
e
l
s
e
:


 
 
r
a
i
s
e
 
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
(
"
p
r
o
v
i
d
e
r
 
m
u
s
t
 
b
e
 
o
l
l
a
m
a
 
o
r
 
o
p
e
n
a
i
-
c
o
m
p
a
t
i
b
l
e
"
)


 
r
e
q
=
u
r
l
l
i
b
.
r
e
q
u
e
s
t
.
R
e
q
u
e
s
t
(
u
r
l
,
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
b
o
d
y
,
e
n
s
u
r
e
_
a
s
c
i
i
=
F
a
l
s
e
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
,
h
e
a
d
e
r
s
=
h
e
a
d
e
r
s
,
m
e
t
h
o
d
=
"
P
O
S
T
"
)


 
l
a
s
t
=
N
o
n
e


 
f
o
r
 
a
t
t
e
m
p
t
 
i
n
 
r
a
n
g
e
(
5
)
:


 
 
t
r
y
:


 
 
 
w
i
t
h
 
u
r
l
l
i
b
.
r
e
q
u
e
s
t
.
u
r
l
o
p
e
n
(
r
e
q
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
2
0
)
 
a
s
 
r
e
s
p
o
n
s
e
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
s
p
o
n
s
e
.
r
e
a
d
(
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
u
t
f
-
8
"
)
)


 
 
 
c
o
n
t
e
n
t
=
(
(
p
a
y
l
o
a
d
.
g
e
t
(
"
m
e
s
s
a
g
e
"
)
 
o
r
 
{
}
)
.
g
e
t
(
"
c
o
n
t
e
n
t
"
)
 
i
f
 
p
r
o
v
i
d
e
r
 
=
=
 
"
o
l
l
a
m
a
"


 
 
 
 
 
 
 
 
 
 
 
 
e
l
s
e
 
(
p
a
y
l
o
a
d
.
g
e
t
(
"
c
h
o
i
c
e
s
"
)
 
o
r
 
[
{
}
]
)
[
0
]
.
g
e
t
(
"
m
e
s
s
a
g
e
"
,
{
}
)
.
g
e
t
(
"
c
o
n
t
e
n
t
"
)
)


 
 
 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
c
o
n
t
e
n
t
,
s
t
r
)
:
 
r
a
i
s
e
 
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
(
"
p
r
o
v
i
d
e
r
 
r
e
s
p
o
n
s
e
 
h
a
s
 
n
o
 
m
e
s
s
a
g
e
 
c
o
n
t
e
n
t
"
)


 
 
 
p
a
r
s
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
c
o
n
t
e
n
t
)


 
 
 
r
e
s
u
l
t
=
p
a
r
s
e
d
.
g
e
t
(
"
e
x
a
m
p
l
e
s
"
)
 
i
f
 
i
s
i
n
s
t
a
n
c
e
(
p
a
r
s
e
d
,
d
i
c
t
)
 
e
l
s
e
 
N
o
n
e


 
 
 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
r
e
s
u
l
t
,
l
i
s
t
)
:
 
r
a
i
s
e
 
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
(
"
p
r
o
v
i
d
e
r
 
r
e
s
p
o
n
s
e
 
m
u
s
t
 
c
o
n
t
a
i
n
 
a
n
 
e
x
a
m
p
l
e
s
 
a
r
r
a
y
"
)


 
 
 
r
e
t
u
r
n
 
r
e
s
u
l
t


 
 
e
x
c
e
p
t
 
(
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
,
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
U
R
L
E
r
r
o
r
,
T
i
m
e
o
u
t
E
r
r
o
r
,
K
e
y
E
r
r
o
r
,
I
n
d
e
x
E
r
r
o
r
,
j
s
o
n
.
J
S
O
N
D
e
c
o
d
e
E
r
r
o
r
,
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
)
 
a
s
 
e
x
c
:


 
 
 
l
a
s
t
=
e
x
c


 
 
 
i
f
 
i
s
i
n
s
t
a
n
c
e
(
e
x
c
,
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
)
 
a
n
d
 
e
x
c
.
c
o
d
e
 
n
o
t
 
i
n
 
{
4
0
8
,
4
2
5
,
4
2
9
,
5
0
0
,
5
0
2
,
5
0
3
,
5
0
4
}
:
 
b
r
e
a
k


 
 
 
t
i
m
e
.
s
l
e
e
p
(
m
i
n
(
2
*
*
a
t
t
e
m
p
t
,
2
0
)
)


 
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
f
"
g
e
n
e
r
a
t
i
o
n
 
r
e
q
u
e
s
t
 
f
a
i
l
e
d
 
a
f
t
e
r
 
r
e
t
r
i
e
s
:
 
{
l
a
s
t
}
"
)


d
e
f
 
c
o
m
m
i
t
_
a
n
d
_
p
u
s
h
_
d
a
t
a
s
e
t
(
p
a
t
h
:
 
P
a
t
h
)
 
-
>
 
N
o
n
e
:


 
r
e
p
o
_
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
_
_
f
i
l
e
_
_
)
.
r
e
s
o
l
v
e
(
)
.
p
a
r
e
n
t
s
[
1
]


 
r
e
s
o
l
v
e
d
=
p
a
t
h
.
r
e
s
o
l
v
e
(
)


 
t
r
y
:
 
r
e
l
a
t
i
v
e
=
r
e
s
o
l
v
e
d
.
r
e
l
a
t
i
v
e
_
t
o
(
r
e
p
o
_
r
o
o
t
.
r
e
s
o
l
v
e
(
)
)


 
e
x
c
e
p
t
 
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
 
a
s
 
e
x
c
:
 
r
a
i
s
e
 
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
(
"
G
i
t
H
u
b
 
o
u
t
p
u
t
 
m
u
s
t
 
b
e
 
i
n
s
i
d
e
 
t
h
e
 
Q
u
a
n
t
a
E
d
g
e
 
r
e
p
o
s
i
t
o
r
y
.
"
)
 
f
r
o
m
 
e
x
c


 
i
f
 
n
o
t
 
r
e
l
a
t
i
v
e
.
p
a
r
t
s
 
o
r
 
r
e
l
a
t
i
v
e
.
p
a
r
t
s
[
0
]
 
!
=
 
"
d
a
t
a
"
:


 
 
r
a
i
s
e
 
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
(
"
G
e
n
e
r
a
t
e
d
 
A
I
 
t
r
a
i
n
i
n
g
 
d
a
t
a
s
e
t
s
 
m
a
y
 
o
n
l
y
 
b
e
 
c
o
m
m
i
t
t
e
d
 
u
n
d
e
r
 
d
a
t
a
/
.
"
)


 
d
e
f
 
g
i
t
(
*
a
r
g
s
:
 
s
t
r
)
 
-
>
 
s
t
r
:


 
 
r
e
t
u
r
n
 
s
u
b
p
r
o
c
e
s
s
.
r
u
n
(
[
"
g
i
t
"
,
*
a
r
g
s
]
,
c
w
d
=
r
e
p
o
_
r
o
o
t
,
c
h
e
c
k
=
T
r
u
e
,
t
e
x
t
=
T
r
u
e
,
s
t
d
o
u
t
=
s
u
b
p
r
o
c
e
s
s
.
P
I
P
E
,
s
t
d
e
r
r
=
s
u
b
p
r
o
c
e
s
s
.
P
I
P
E
)
.
s
t
d
o
u
t
.
s
t
r
i
p
(
)


 
b
r
a
n
c
h
=
g
i
t
(
"
b
r
a
n
c
h
"
,
"
-
-
s
h
o
w
-
c
u
r
r
e
n
t
"
)


 
i
f
 
b
r
a
n
c
h
!
=
"
m
a
i
n
"
:
 
r
a
i
s
e
 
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
(
f
"
R
e
f
u
s
i
n
g
 
t
o
 
p
u
s
h
 
d
a
t
a
s
e
t
 
f
r
o
m
 
b
r
a
n
c
h
 
{
b
r
a
n
c
h
!
r
}
;
 
s
w
i
t
c
h
 
t
o
 
m
a
i
n
 
f
i
r
s
t
.
"
)


 
g
i
t
(
"
f
e
t
c
h
"
,
"
o
r
i
g
i
n
"
,
"
m
a
i
n
"
)


 
i
f
 
g
i
t
(
"
r
e
v
-
p
a
r
s
e
"
,
"
H
E
A
D
"
)
!
=
g
i
t
(
"
r
e
v
-
p
a
r
s
e
"
,
"
o
r
i
g
i
n
/
m
a
i
n
"
)
:


 
 
r
a
i
s
e
 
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
(
"
L
o
c
a
l
 
m
a
i
n
 
i
s
 
n
o
t
 
e
x
a
c
t
l
y
 
a
l
i
g
n
e
d
 
w
i
t
h
 
o
r
i
g
i
n
/
m
a
i
n
.
 
P
u
l
l
/
r
e
c
o
n
c
i
l
e
 
f
i
r
s
t
;
 
d
a
t
a
s
e
t
 
w
a
s
 
n
o
t
 
p
u
s
h
e
d
.
"
)


 
g
i
t
(
"
a
d
d
"
,
"
-
-
"
,
s
t
r
(
r
e
l
a
t
i
v
e
)
)


 
c
h
a
n
g
e
d
=
s
u
b
p
r
o
c
e
s
s
.
r
u
n
(
[
"
g
i
t
"
,
"
d
i
f
f
"
,
"
-
-
c
a
c
h
e
d
"
,
"
-
-
q
u
i
e
t
"
,
"
-
-
"
,
s
t
r
(
r
e
l
a
t
i
v
e
)
]
,
c
w
d
=
r
e
p
o
_
r
o
o
t
)


 
i
f
 
c
h
a
n
g
e
d
.
r
e
t
u
r
n
c
o
d
e
=
=
0
:


 
 
p
r
i
n
t
(
"
N
o
 
d
a
t
a
s
e
t
 
c
h
a
n
g
e
s
 
t
o
 
c
o
m
m
i
t
.
"
)


 
 
r
e
t
u
r
n


 
i
f
 
c
h
a
n
g
e
d
.
r
e
t
u
r
n
c
o
d
e
 
n
o
t
 
i
n
 
(
0
,
1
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
U
n
a
b
l
e
 
t
o
 
i
n
s
p
e
c
t
 
s
t
a
g
e
d
 
d
a
t
a
s
e
t
 
c
h
a
n
g
e
s
.
"
)


 
s
u
b
p
r
o
c
e
s
s
.
r
u
n
(
[
"
g
i
t
"
,
"
c
o
m
m
i
t
"
,
"
-
-
o
n
l
y
"
,
"
-
m
"
,
"
S
a
v
e
 
g
e
n
e
r
a
t
e
d
 
Q
u
a
n
t
a
E
d
g
e
 
A
I
 
t
r
a
i
n
i
n
g
 
d
a
t
a
"
,
"
-
-
"
,
s
t
r
(
r
e
l
a
t
i
v
e
)
]
,
c
w
d
=
r
e
p
o
_
r
o
o
t
,
c
h
e
c
k
=
T
r
u
e
)


 
g
i
t
(
"
p
u
s
h
"
,
"
o
r
i
g
i
n
"
,
"
m
a
i
n
"
)


 
p
r
i
n
t
(
f
"
C
o
m
m
i
t
t
e
d
 
a
n
d
 
p
u
s
h
e
d
 
d
a
t
a
s
e
t
 
t
o
 
m
a
i
n
:
 
{
r
e
l
a
t
i
v
e
.
a
s
_
p
o
s
i
x
(
)
}
"
)




d
e
f
 
c
m
d
_
g
e
n
e
r
a
t
e
(
a
:
 
a
r
g
p
a
r
s
e
.
N
a
m
e
s
p
a
c
e
)
 
-
>
 
i
n
t
:


 
i
f
 
n
o
t
 
a
.
g
e
n
e
r
a
t
e
:


 
 
p
r
i
n
t
(
"
D
R
Y
 
R
U
N
:
 
n
o
 
m
o
d
e
l
 
r
e
q
u
e
s
t
 
m
a
d
e
.
 
U
s
e
 
-
-
g
e
n
e
r
a
t
e
 
t
o
 
r
u
n
 
t
h
e
 
s
e
l
e
c
t
e
d
 
p
r
o
v
i
d
e
r
.
"
)


 
 
p
r
i
n
t
(
f
"
P
r
o
v
i
d
e
r
:
 
{
a
.
p
r
o
v
i
d
e
r
}
;
 
i
n
p
u
t
 
d
i
r
e
c
t
o
r
y
:
 
{
a
.
i
n
p
u
t
_
d
i
r
}
;
 
t
a
r
g
e
t
:
 
{
a
.
t
a
r
g
e
t
}
;
 
b
a
t
c
h
 
s
i
z
e
:
 
{
a
.
b
a
t
c
h
_
s
i
z
e
}
"
)


 
 
r
e
t
u
r
n
 
0


 
p
r
o
v
i
d
e
r
=
a
.
p
r
o
v
i
d
e
r


 
m
o
d
e
l
=
(
a
.
m
o
d
e
l
 
o
r
 
o
s
.
g
e
t
e
n
v
(
"
Q
U
A
N
T
A
E
D
G
E
_
T
R
A
I
N
I
N
G
_
D
A
T
A
_
M
O
D
E
L
"
,
"
"
)
.
s
t
r
i
p
(
)
 
o
r
 
(
"
q
w
e
n
2
.
5
:
1
.
5
b
"
 
i
f
 
p
r
o
v
i
d
e
r
 
=
=
 
"
o
l
l
a
m
a
"
 
e
l
s
e
 
"
"
)
)


 
i
f
 
n
o
t
 
m
o
d
e
l
:
 
r
a
i
s
e
 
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
(
"
S
e
t
 
-
-
m
o
d
e
l
 
o
r
 
Q
U
A
N
T
A
E
D
G
E
_
T
R
A
I
N
I
N
G
_
D
A
T
A
_
M
O
D
E
L
.
"
)


 
i
f
 
p
r
o
v
i
d
e
r
 
=
=
 
"
o
l
l
a
m
a
"
:


 
 
b
a
s
e
=
(
a
.
e
n
d
p
o
i
n
t
 
o
r
 
o
s
.
g
e
t
e
n
v
(
"
Q
U
A
N
T
A
E
D
G
E
_
O
L
L
A
M
A
_
U
R
L
"
,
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
)
)
.
s
t
r
i
p
(
)


 
 
p
a
r
s
e
d
=
u
r
l
l
i
b
.
p
a
r
s
e
.
u
r
l
p
a
r
s
e
(
b
a
s
e
)


 
 
i
f
 
p
a
r
s
e
d
.
s
c
h
e
m
e
 
!
=
 
"
h
t
t
p
"
 
o
r
 
p
a
r
s
e
d
.
h
o
s
t
n
a
m
e
 
n
o
t
 
i
n
 
{
"
l
o
c
a
l
h
o
s
t
"
,
"
1
2
7
.
0
.
0
.
1
"
,
"
:
:
1
"
}
 
o
r
 
p
a
r
s
e
d
.
u
s
e
r
n
a
m
e
 
o
r
 
p
a
r
s
e
d
.
p
a
s
s
w
o
r
d
:


 
 
 
r
a
i
s
e
 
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
(
"
T
h
e
 
O
l
l
a
m
a
 
p
r
o
v
i
d
e
r
 
m
u
s
t
 
u
s
e
 
u
n
a
u
t
h
e
n
t
i
c
a
t
e
d
 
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
;
 
n
o
 
h
o
s
t
e
d
 
e
n
d
p
o
i
n
t
 
i
s
 
a
l
l
o
w
e
d
 
i
n
 
l
o
c
a
l
 
m
o
d
e
.
"
)


 
 
k
e
y
=
"
"


 
e
l
i
f
 
p
r
o
v
i
d
e
r
 
=
=
 
"
o
p
e
n
a
i
-
c
o
m
p
a
t
i
b
l
e
"
:


 
 
b
a
s
e
=
(
a
.
e
n
d
p
o
i
n
t
 
o
r
 
o
s
.
g
e
t
e
n
v
(
"
O
P
E
N
A
I
_
A
P
I
_
B
A
S
E
_
U
R
L
"
,
"
h
t
t
p
s
:
/
/
a
p
i
.
o
p
e
n
a
i
.
c
o
m
"
)
)
.
s
t
r
i
p
(
)


 
 
p
a
r
s
e
d
=
u
r
l
l
i
b
.
p
a
r
s
e
.
u
r
l
p
a
r
s
e
(
b
a
s
e
)


 
 
i
f
 
p
a
r
s
e
d
.
s
c
h
e
m
e
 
!
=
 
"
h
t
t
p
s
"
 
o
r
 
n
o
t
 
p
a
r
s
e
d
.
h
o
s
t
n
a
m
e
 
o
r
 
p
a
r
s
e
d
.
u
s
e
r
n
a
m
e
 
o
r
 
p
a
r
s
e
d
.
p
a
s
s
w
o
r
d
:


 
 
 
r
a
i
s
e
 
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
(
"
E
x
t
e
r
n
a
l
 
O
p
e
n
A
I
-
c
o
m
p
a
t
i
b
l
e
 
e
n
d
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
 
u
s
e
 
H
T
T
P
S
 
w
i
t
h
o
u
t
 
U
R
L
-
e
m
b
e
d
d
e
d
 
c
r
e
d
e
n
t
i
a
l
s
.
"
)


 
 
i
f
 
n
o
t
 
a
.
c
o
n
f
i
r
m
_
e
x
t
e
r
n
a
l
_
p
r
o
c
e
s
s
i
n
g
:


 
 
 
r
a
i
s
e
 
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
(
"
P
a
s
s
 
-
-
c
o
n
f
i
r
m
-
e
x
t
e
r
n
a
l
-
p
r
o
c
e
s
s
i
n
g
 
o
n
l
y
 
a
f
t
e
r
 
r
e
v
i
e
w
i
n
g
 
p
r
o
v
i
d
e
r
 
p
r
i
v
a
c
y
/
r
i
g
h
t
s
.
"
)


 
 
k
e
y
=
o
s
.
g
e
t
e
n
v
(
"
O
P
E
N
A
I
_
A
P
I
_
K
E
Y
"
,
"
"
)
.
s
t
r
i
p
(
)


 
 
i
f
 
n
o
t
 
k
e
y
:
 
r
a
i
s
e
 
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
(
"
O
P
E
N
A
I
_
A
P
I
_
K
E
Y
 
i
s
 
r
e
q
u
i
r
e
d
 
o
n
l
y
 
f
o
r
 
a
n
 
e
x
p
l
i
c
i
t
l
y
 
s
e
l
e
c
t
e
d
 
e
x
t
e
r
n
a
l
 
p
r
o
v
i
d
e
r
.
"
)


 
e
l
s
e
:


 
 
r
a
i
s
e
 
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
(
"
U
n
k
n
o
w
n
 
p
r
o
v
i
d
e
r
 
s
e
l
e
c
t
i
o
n
.
"
)


 
p
a
t
h
s
=
s
o
r
t
e
d
(
a
.
i
n
p
u
t
_
d
i
r
.
r
g
l
o
b
(
"
*
.
j
s
o
n
"
)
)


 
i
f
 
n
o
t
 
p
a
t
h
s
:
 
r
a
i
s
e
 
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
(
f
"
N
o
 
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
 
J
S
O
N
 
f
i
l
e
s
 
f
o
u
n
d
 
i
n
 
{
a
.
i
n
p
u
t
_
d
i
r
}
.
 
K
e
e
p
 
r
a
w
 
b
u
n
d
l
e
s
 
p
r
i
v
a
t
e
;
 
s
e
e
 
d
o
c
s
/
a
i
/
t
r
a
i
n
i
n
g
-
d
a
t
a
s
e
t
-
p
l
a
n
.
m
d
.
"
)


 
s
o
u
r
c
e
s
=
[
]


 
f
o
r
 
p
 
i
n
 
p
a
t
h
s
:


 
 
t
r
y
:


 
 
 
r
a
w
=
l
o
a
d
_
j
s
o
n
(
p
)


 
 
 
i
f
 
i
s
i
n
s
t
a
n
c
e
(
r
a
w
,
d
i
c
t
)
 
a
n
d
 
r
a
w
.
g
e
t
(
"
b
u
n
d
l
e
_
s
t
a
t
u
s
"
)
=
=
"
D
R
A
F
T
_
E
X
T
R
A
C
T
I
O
N
_
O
N
L
Y
"
:
 
s
o
u
r
c
e
s
.
a
p
p
e
n
d
(
c
h
e
c
k
_
s
o
u
r
c
e
(
r
a
w
,
p
)
)


 
 
e
x
c
e
p
t
 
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
j
s
o
n
.
J
S
O
N
D
e
c
o
d
e
E
r
r
o
r
)
 
a
s
 
e
:
 
p
r
i
n
t
(
f
"
S
k
i
p
p
i
n
g
 
u
n
u
s
a
b
l
e
 
i
n
p
u
t
 
{
p
}
:
 
{
e
}
"
,
f
i
l
e
=
s
y
s
.
s
t
d
e
r
r
)


 
i
f
 
n
o
t
 
s
o
u
r
c
e
s
:
 
r
a
i
s
e
 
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
(
"
N
o
 
v
a
l
i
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
 
b
u
n
d
l
e
s
 
f
o
u
n
d
.
"
)


 
c
h
a
p
t
e
r
s
=
[
]


 
f
o
r
 
s
 
i
n
 
s
o
u
r
c
e
s
:


 
 
f
o
r
 
c
h
 
i
n
 
s
[
"
c
h
a
p
t
e
r
s
"
]
:


 
 
 
c
h
a
p
t
e
r
s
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
s
o
u
r
c
e
_
b
u
n
d
l
e
"
:
s
,
"
c
h
a
p
t
e
r
"
:
c
h
}
)


 
i
f
 
l
e
n
(
{
(
x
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
u
n
d
l
e
"
]
[
"
c
l
a
s
s
_
c
o
d
e
"
]
,
x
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
u
n
d
l
e
"
]
[
"
s
u
b
j
e
c
t
_
c
o
d
e
"
]
)
 
f
o
r
 
x
 
i
n
 
c
h
a
p
t
e
r
s
}
)
 
<
 
6
:


 
 
p
r
i
n
t
(
"
W
A
R
N
I
N
G
:
 
s
o
u
r
c
e
 
i
n
p
u
t
s
 
d
o
 
n
o
t
 
c
o
v
e
r
 
a
l
l
 
s
i
x
 
c
l
a
s
s
-
s
u
b
j
e
c
t
 
t
r
a
c
k
s
;
 
o
u
t
p
u
t
 
c
o
v
e
r
a
g
e
 
w
i
l
l
 
b
e
 
i
n
c
o
m
p
l
e
t
e
.
"
,
f
i
l
e
=
s
y
s
.
s
t
d
e
r
r
)


 
o
u
t
=
a
.
o
u
t
p
u
t
;
 
o
u
t
.
p
a
r
e
n
t
.
m
k
d
i
r
(
p
a
r
e
n
t
s
=
T
r
u
e
,
e
x
i
s
t
_
o
k
=
T
r
u
e
)


 
e
x
i
s
t
i
n
g
=
r
e
a
d
_
j
s
o
n
l
(
o
u
t
)
 
i
f
 
o
u
t
.
e
x
i
s
t
s
(
)
 
e
l
s
e
 
[
]


 
s
e
e
n
=
{
r
.
g
e
t
(
"
e
x
a
m
p
l
e
_
i
d
"
)
 
f
o
r
 
r
 
i
n
 
e
x
i
s
t
i
n
g
}
;
 
c
o
u
n
t
=
l
e
n
(
e
x
i
s
t
i
n
g
)
;
 
c
a
l
l
s
=
0
;
 
c
u
r
s
o
r
=
0


 
#
 
R
e
s
u
m
e
 
b
y
 
a
p
p
e
n
d
i
n
g
 
o
n
l
y
 
n
e
w
 
r
e
c
o
r
d
s
;
 
a
 
s
t
a
b
l
e
 
I
D
 
m
a
k
e
s
 
r
e
r
u
n
s
 
s
a
f
e
.


 
w
h
i
l
e
 
c
o
u
n
t
 
<
 
a
.
t
a
r
g
e
t
 
a
n
d
 
c
a
l
l
s
 
<
 
a
.
m
a
x
_
a
p
i
_
c
a
l
l
s
:


 
 
i
t
e
m
=
c
h
a
p
t
e
r
s
[
c
u
r
s
o
r
 
%
 
l
e
n
(
c
h
a
p
t
e
r
s
)
]
;
 
c
u
r
s
o
r
+
=
1


 
 
l
a
n
g
=
"
h
i
"
 
i
f
 
(
c
o
u
n
t
 
%
 
5
)
 
<
 
3
 
e
l
s
e
 
"
e
n
"


 
 
c
t
x
=
i
t
e
m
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
u
n
d
l
e
"
]


 
 
c
a
l
l
s
+
=
1


 
 
g
e
n
_
c
o
n
t
e
x
t
=
{
"
c
h
a
p
t
e
r
"
:
i
t
e
m
[
"
c
h
a
p
t
e
r
"
]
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
c
t
x
[
"
s
o
u
r
c
e
"
]
,
"
c
u
r
r
i
c
u
l
u
m
"
:
c
t
x
[
"
c
u
r
r
i
c
u
l
u
m
"
]
}


 
 
t
r
y
:
 
g
e
n
e
r
a
t
e
d
=
r
e
q
u
e
s
t
_
e
x
a
m
p
l
e
s
(
g
e
n
_
c
o
n
t
e
x
t
,
l
a
n
g
,
m
i
n
(
a
.
b
a
t
c
h
_
s
i
z
e
,
a
.
t
a
r
g
e
t
-
c
o
u
n
t
)
,
m
o
d
e
l
,
b
a
s
e
,
k
e
y
,
p
r
o
v
i
d
e
r
=
p
r
o
v
i
d
e
r
)


 
 
e
x
c
e
p
t
 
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
 
a
s
 
e
:


 
 
 
p
r
i
n
t
(
s
t
r
(
e
)
,
f
i
l
e
=
s
y
s
.
s
t
d
e
r
r
)
;
 
c
o
n
t
i
n
u
e


 
 
p
a
g
e
_
n
u
m
s
=
s
e
t
(
g
e
n
_
c
o
n
t
e
x
t
.
g
e
t
(
"
c
o
n
t
e
x
t
_
p
a
g
e
s
"
,
[
]
)
)


 
 
f
o
r
 
n
,
g
 
i
n
 
e
n
u
m
e
r
a
t
e
(
g
e
n
e
r
a
t
e
d
)
:


 
 
 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
g
,
d
i
c
t
)
:
 
c
o
n
t
i
n
u
e


 
 
 
s
t
u
d
e
n
t
=
s
t
r
(
g
.
g
e
t
(
"
s
t
u
d
e
n
t
_
m
e
s
s
a
g
e
"
,
"
"
)
)
.
s
t
r
i
p
(
)
;
 
a
s
s
i
s
t
a
n
t
=
s
t
r
(
g
.
g
e
t
(
"
a
s
s
i
s
t
a
n
t
_
m
e
s
s
a
g
e
"
,
"
"
)
)
.
s
t
r
i
p
(
)


 
 
 
p
a
g
e
s
=
g
.
g
e
t
(
"
s
o
u
r
c
e
_
p
a
g
e
s
"
)


 
 
 
i
f
 
n
o
t
 
s
t
u
d
e
n
t
 
o
r
 
n
o
t
 
a
s
s
i
s
t
a
n
t
 
o
r
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
p
a
g
e
s
,
l
i
s
t
)
 
o
r
 
n
o
t
 
p
a
g
e
s
 
o
r
 
a
n
y
(
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
p
,
i
n
t
)
 
o
r
 
p
 
n
o
t
 
i
n
 
p
a
g
e
_
n
u
m
s
 
f
o
r
 
p
 
i
n
 
p
a
g
e
s
)
:
 
c
o
n
t
i
n
u
e


 
 
 
e
t
=
g
.
g
e
t
(
"
e
x
a
m
p
l
e
_
t
y
p
e
"
)


 
 
 
i
f
 
e
t
 
n
o
t
 
i
n
 
T
Y
P
E
S
:
 
c
o
n
t
i
n
u
e


 
 
 
r
o
w
=
{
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
:
[
{
"
r
o
l
e
"
:
"
s
y
s
t
e
m
"
,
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
S
Y
S
T
E
M
S
[
l
a
n
g
]
}
,
{
"
r
o
l
e
"
:
"
u
s
e
r
"
,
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
s
t
u
d
e
n
t
}
,
{
"
r
o
l
e
"
:
"
a
s
s
i
s
t
a
n
t
"
,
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
a
s
s
i
s
t
a
n
t
}
]
,


 
 
 
 
"
m
e
t
a
d
a
t
a
"
:
{
"
c
l
a
s
s
_
c
o
d
e
"
:
c
t
x
[
"
c
l
a
s
s
_
c
o
d
e
"
]
,
"
s
u
b
j
e
c
t
_
c
o
d
e
"
:
c
t
x
[
"
s
u
b
j
e
c
t
_
c
o
d
e
"
]
,
"
l
a
n
g
u
a
g
e
"
:
l
a
n
g
,
"
c
h
a
p
t
e
r
_
c
o
d
e
"
:
i
t
e
m
[
"
c
h
a
p
t
e
r
"
]
[
"
c
o
d
e
"
]
,
"
e
x
a
m
p
l
e
_
t
y
p
e
"
:
e
t
,


 
 
 
 
"
s
o
u
r
c
e
_
i
d
"
:
s
h
a
(
s
t
r
(
c
t
x
[
"
s
o
u
r
c
e
"
]
[
"
u
r
l
"
]
)
+
"
|
"
+
s
t
r
(
c
t
x
[
"
s
o
u
r
c
e
"
]
[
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
]
)
)
[
:
2
4
]
,
"
s
o
u
r
c
e
_
t
i
t
l
e
"
:
c
t
x
[
"
s
o
u
r
c
e
"
]
[
"
t
i
t
l
e
"
]
,
"
s
o
u
r
c
e
_
u
r
l
"
:
c
t
x
[
"
s
o
u
r
c
e
"
]
[
"
u
r
l
"
]
,
"
s
o
u
r
c
e
_
e
d
i
t
i
o
n
"
:
c
t
x
[
"
s
o
u
r
c
e
"
]
[
"
e
d
i
t
i
o
n
"
]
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
c
t
x
[
"
s
o
u
r
c
e
"
]
[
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
]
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
a
g
e
s
"
:
s
o
r
t
e
d
(
s
e
t
(
p
a
g
e
s
)
)
,
"
g
e
n
e
r
a
t
i
o
n
_
m
o
d
e
l
"
:
m
o
d
e
l
,
"
g
e
n
e
r
a
t
i
o
n
_
p
r
o
v
i
d
e
r
"
:
p
r
o
v
i
d
e
r
,
"
r
e
v
i
e
w
_
s
t
a
t
u
s
"
:
"
m
a
c
h
i
n
e
_
v
a
l
i
d
a
t
e
d
_
d
r
a
f
t
"
,
"
r
i
g
h
t
s
_
s
t
a
t
u
s
"
:
"
p
e
n
d
i
n
g
_
r
e
v
i
e
w
"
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
_
g
r
o
u
p
_
i
d
"
:
N
o
n
e
}
}


 
 
 
r
o
w
[
"
e
x
a
m
p
l
e
_
i
d
"
]
=
"
q
e
-
"
+
s
h
a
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
r
o
w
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
,
e
n
s
u
r
e
_
a
s
c
i
i
=
F
a
l
s
e
,
s
o
r
t
_
k
e
y
s
=
T
r
u
e
)
+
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
r
o
w
[
"
m
e
t
a
d
a
t
a
"
]
,
s
o
r
t
_
k
e
y
s
=
T
r
u
e
)
)
[
:
2
4
]


 
 
 
i
f
 
r
o
w
[
"
e
x
a
m
p
l
e
_
i
d
"
]
 
n
o
t
 
i
n
 
s
e
e
n
:


 
 
 
 
e
x
i
s
t
i
n
g
.
a
p
p
e
n
d
(
r
o
w
)
;
 
s
e
e
n
.
a
d
d
(
r
o
w
[
"
e
x
a
m
p
l
e
_
i
d
"
]
)
;
 
c
o
u
n
t
+
=
1


 
 
 
 
i
f
 
c
o
u
n
t
>
=
a
.
t
a
r
g
e
t
:
 
b
r
e
a
k


 
 
w
r
i
t
e
_
j
s
o
n
l
(
o
u
t
,
e
x
i
s
t
i
n
g
)


 
 
i
f
 
c
a
l
l
s
%
1
0
=
=
0
:
 
p
r
i
n
t
(
f
"
c
a
l
l
s
=
{
c
a
l
l
s
}
 
r
e
c
o
r
d
s
=
{
c
o
u
n
t
}
/
{
a
.
t
a
r
g
e
t
}
"
)


 
i
f
 
a
.
c
o
m
m
i
t
_
a
n
d
_
p
u
s
h
:
 
c
o
m
m
i
t
_
a
n
d
_
p
u
s
h
_
d
a
t
a
s
e
t
(
o
u
t
)


 
p
r
i
n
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
o
u
t
p
u
t
"
:
s
t
r
(
o
u
t
)
,
"
d
r
a
f
t
_
r
e
c
o
r
d
s
"
:
l
e
n
(
e
x
i
s
t
i
n
g
)
,
"
t
a
r
g
e
t
"
:
a
.
t
a
r
g
e
t
,
"
a
p
i
_
c
a
l
l
s
"
:
c
a
l
l
s
,
"
s
t
a
t
u
s
"
:
"
D
R
A
F
T
S
_
O
N
L
Y
"
,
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
"
:
m
a
x
(
0
,
a
.
t
a
r
g
e
t
-
l
e
n
(
e
x
i
s
t
i
n
g
)
)
}
,
e
n
s
u
r
e
_
a
s
c
i
i
=
F
a
l
s
e
,
i
n
d
e
n
t
=
2
)
)


 
r
e
t
u
r
n
 
0


d
e
f
 
m
e
s
s
a
g
e
s
_
o
k
(
r
o
w
:
 
A
n
y
)
 
-
>
 
b
o
o
l
:


 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
r
o
w
,
d
i
c
t
)
 
o
r
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
r
o
w
.
g
e
t
(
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
)
,
l
i
s
t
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


 
m
s
g
s
=
r
o
w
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


 
i
f
 
l
e
n
(
m
s
g
s
)
<
3
 
o
r
 
a
n
y
(
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
m
,
d
i
c
t
)
 
f
o
r
 
m
 
i
n
 
m
s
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


 
r
e
t
u
r
n
 
m
s
g
s
[
0
]
.
g
e
t
(
"
r
o
l
e
"
)
=
=
"
s
y
s
t
e
m
"
 
a
n
d
 
a
n
y
(
m
.
g
e
t
(
"
r
o
l
e
"
)
=
=
"
u
s
e
r
"
 
a
n
d
 
s
t
r
(
m
.
g
e
t
(
"
c
o
n
t
e
n
t
"
,
"
"
)
)
.
s
t
r
i
p
(
)
 
f
o
r
 
m
 
i
n
 
m
s
g
s
)
 
a
n
d
 
a
n
y
(
m
.
g
e
t
(
"
r
o
l
e
"
)
=
=
"
a
s
s
i
s
t
a
n
t
"
 
a
n
d
 
s
t
r
(
m
.
g
e
t
(
"
c
o
n
t
e
n
t
"
,
"
"
)
)
.
s
t
r
i
p
(
)
 
f
o
r
 
m
 
i
n
 
m
s
g
s
)




d
e
f
 
s
i
m
h
a
s
h
(
t
e
x
t
:
 
s
t
r
)
 
-
>
 
i
n
t
:


 
t
o
k
e
n
s
=
r
e
.
f
i
n
d
a
l
l
(
r
"
[
\
w
\
u
0
9
0
0
-
\
u
0
9
7
f
]
+
"
,
n
o
r
m
(
t
e
x
t
)
)


 
i
f
 
n
o
t
 
t
o
k
e
n
s
:
 
r
e
t
u
r
n
 
0


 
w
e
i
g
h
t
s
=
[
0
]
*
6
4


 
f
o
r
 
t
o
k
e
n
 
i
n
 
t
o
k
e
n
s
:


 
 
h
=
i
n
t
(
h
a
s
h
l
i
b
.
b
l
a
k
e
2
b
(
t
o
k
e
n
.
e
n
c
o
d
e
(
)
,
d
i
g
e
s
t
_
s
i
z
e
=
8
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
1
6
)


 
 
f
o
r
 
i
 
i
n
 
r
a
n
g
e
(
6
4
)
:
 
w
e
i
g
h
t
s
[
i
]
+
=
1
 
i
f
 
h
&
(
1
<
<
i
)
 
e
l
s
e
 
-
1


 
r
e
t
u
r
n
 
s
u
m
(
1
<
<
i
 
f
o
r
 
i
,
w
 
i
n
 
e
n
u
m
e
r
a
t
e
(
w
e
i
g
h
t
s
)
 
i
f
 
w
>
=
0
)


d
e
f
 
p
r
o
m
p
t
_
o
f
(
r
o
w
:
d
i
c
t
[
s
t
r
,
A
n
y
]
)
-
>
s
t
r
:


 
r
e
t
u
r
n
 
"
 
"
.
j
o
i
n
(
s
t
r
(
m
.
g
e
t
(
"
c
o
n
t
e
n
t
"
,
"
"
)
)
 
f
o
r
 
m
 
i
n
 
r
o
w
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
 
i
f
 
m
.
g
e
t
(
"
r
o
l
e
"
)
=
=
"
u
s
e
r
"
)


d
e
f
 
d
e
d
u
p
l
i
c
a
t
e
(
r
o
w
s
:
l
i
s
t
[
d
i
c
t
[
s
t
r
,
A
n
y
]
]
)
-
>
t
u
p
l
e
[
l
i
s
t
[
d
i
c
t
[
s
t
r
,
A
n
y
]
]
,
i
n
t
]
:


 
k
e
p
t
=
[
]
;
 
e
x
a
c
t
=
s
e
t
(
)
;
 
p
r
o
m
p
t
_
e
x
a
c
t
=
s
e
t
(
)
;
 
b
u
c
k
e
t
s
=
d
e
f
a
u
l
t
d
i
c
t
(
l
i
s
t
)
;
 
d
r
o
p
p
e
d
=
0


 
f
o
r
 
r
o
w
 
i
n
 
r
o
w
s
:


 
 
c
o
n
t
e
n
t
=
s
h
a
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
r
o
w
.
g
e
t
(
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
)
,
e
n
s
u
r
e
_
a
s
c
i
i
=
F
a
l
s
e
,
s
o
r
t
_
k
e
y
s
=
T
r
u
e
)
)


 
 
p
r
o
m
p
t
=
n
o
r
m
(
p
r
o
m
p
t
_
o
f
(
r
o
w
)
)
;
 
p
k
e
y
=
(
r
o
w
.
g
e
t
(
"
m
e
t
a
d
a
t
a
"
,
{
}
)
.
g
e
t
(
"
c
l
a
s
s
_
c
o
d
e
"
)
,
r
o
w
.
g
e
t
(
"
m
e
t
a
d
a
t
a
"
,
{
}
)
.
g
e
t
(
"
s
u
b
j
e
c
t
_
c
o
d
e
"
)
,
r
o
w
.
g
e
t
(
"
m
e
t
a
d
a
t
a
"
,
{
}
)
.
g
e
t
(
"
l
a
n
g
u
a
g
e
"
)
,
s
h
a
(
p
r
o
m
p
t
)
)


 
 
i
f
 
c
o
n
t
e
n
t
 
i
n
 
e
x
a
c
t
 
o
r
 
p
k
e
y
 
i
n
 
p
r
o
m
p
t
_
e
x
a
c
t
:
 
d
r
o
p
p
e
d
+
=
1
;
 
c
o
n
t
i
n
u
e


 
 
s
h
=
s
i
m
h
a
s
h
(
p
r
o
m
p
t
)
;
 
m
e
t
a
=
r
o
w
.
g
e
t
(
"
m
e
t
a
d
a
t
a
"
,
{
}
)


 
 
g
r
o
u
p
=
(
m
e
t
a
.
g
e
t
(
"
c
l
a
s
s
_
c
o
d
e
"
)
,
m
e
t
a
.
g
e
t
(
"
s
u
b
j
e
c
t
_
c
o
d
e
"
)
,
m
e
t
a
.
g
e
t
(
"
l
a
n
g
u
a
g
e
"
)
)


 
 
c
a
n
d
i
d
a
t
e
s
=
s
e
t
(
)


 
 
f
o
r
 
s
h
i
f
t
 
i
n
 
(
0
,
1
6
,
3
2
,
4
8
)
:
 
c
a
n
d
i
d
a
t
e
s
.
u
p
d
a
t
e
(
b
u
c
k
e
t
s
[
(
g
r
o
u
p
,
(
s
h
>
>
s
h
i
f
t
)
&
6
5
5
3
5
)
]
)


 
 
n
e
a
r
=
F
a
l
s
e


 
 
f
o
r
 
i
d
x
 
i
n
 
c
a
n
d
i
d
a
t
e
s
:


 
 
 
o
t
h
e
r
=
n
o
r
m
(
p
r
o
m
p
t
_
o
f
(
k
e
p
t
[
i
d
x
]
)
)


 
 
 
i
f
 
l
e
n
(
p
r
o
m
p
t
)
>
2
5
 
a
n
d
 
l
e
n
(
o
t
h
e
r
)
>
2
5
 
a
n
d
 
(
s
h
 
^
 
s
i
m
h
a
s
h
(
o
t
h
e
r
)
)
.
b
i
t
_
c
o
u
n
t
(
)
<
=
3
 
a
n
d
 
d
i
f
f
l
i
b
.
S
e
q
u
e
n
c
e
M
a
t
c
h
e
r
(
N
o
n
e
,
p
r
o
m
p
t
,
o
t
h
e
r
)
.
r
a
t
i
o
(
)
>
=
0
.
9
2
:


 
 
 
 
n
e
a
r
=
T
r
u
e
;
 
b
r
e
a
k


 
 
i
f
 
n
e
a
r
:
 
d
r
o
p
p
e
d
+
=
1
;
 
c
o
n
t
i
n
u
e


 
 
i
d
x
=
l
e
n
(
k
e
p
t
)
;
 
k
e
p
t
.
a
p
p
e
n
d
(
r
o
w
)
;
 
e
x
a
c
t
.
a
d
d
(
c
o
n
t
e
n
t
)
;
 
p
r
o
m
p
t
_
e
x
a
c
t
.
a
d
d
(
p
k
e
y
)


 
 
f
o
r
 
s
h
i
f
t
 
i
n
 
(
0
,
1
6
,
3
2
,
4
8
)
:
 
b
u
c
k
e
t
s
[
(
g
r
o
u
p
,
(
s
h
>
>
s
h
i
f
t
)
&
6
5
5
3
5
)
]
.
a
p
p
e
n
d
(
i
d
x
)


 
r
e
t
u
r
n
 
k
e
p
t
,
d
r
o
p
p
e
d


d
e
f
 
s
p
l
i
t
_
r
o
w
s
(
r
o
w
s
:
l
i
s
t
[
d
i
c
t
[
s
t
r
,
A
n
y
]
]
)
-
>
d
i
c
t
[
s
t
r
,
l
i
s
t
[
d
i
c
t
[
s
t
r
,
A
n
y
]
]
]
:


 
r
e
s
u
l
t
=
{
"
t
r
a
i
n
"
:
[
]
,
"
v
a
l
i
d
a
t
i
o
n
"
:
[
]
,
"
t
e
s
t
"
:
[
]
}


 
f
o
r
 
r
o
w
 
i
n
 
r
o
w
s
:


 
 
m
=
r
o
w
.
g
e
t
(
"
m
e
t
a
d
a
t
a
"
,
{
}
)


 
 
g
r
o
u
p
=
"
|
"
.
j
o
i
n
(
s
t
r
(
m
.
g
e
t
(
k
,
"
"
)
)
 
f
o
r
 
k
 
i
n
 
(
"
c
l
a
s
s
_
c
o
d
e
"
,
"
s
u
b
j
e
c
t
_
c
o
d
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
i
d
"
,
"
c
h
a
p
t
e
r
_
c
o
d
e
"
)
)


 
 
n
=
i
n
t
(
s
h
a
(
g
r
o
u
p
)
[
:
8
]
,
1
6
)
%
1
0
0


 
 
s
p
l
i
t
=
"
t
r
a
i
n
"
 
i
f
 
n
<
8
0
 
e
l
s
e
 
(
"
v
a
l
i
d
a
t
i
o
n
"
 
i
f
 
n
<
9
0
 
e
l
s
e
 
"
t
e
s
t
"
)


 
 
r
e
s
u
l
t
[
s
p
l
i
t
]
.
a
p
p
e
n
d
(
r
o
w
)


 
r
e
t
u
r
n
 
r
e
s
u
l
t


d
e
f
 
v
a
l
i
d
a
t
e
_
r
o
w
s
(
r
o
w
s
:
l
i
s
t
[
d
i
c
t
[
s
t
r
,
A
n
y
]
]
,
 
r
e
q
u
i
r
e
_
a
p
p
r
o
v
e
d
:
b
o
o
l
=
F
a
l
s
e
)
-
>
l
i
s
t
[
s
t
r
]
:


 
e
r
r
o
r
s
=
[
]
;
 
i
d
s
=
s
e
t
(
)


 
f
o
r
 
i
,
r
o
w
 
i
n
 
e
n
u
m
e
r
a
t
e
(
r
o
w
s
,
1
)
:


 
 
l
a
b
e
l
=
f
"
r
e
c
o
r
d
 
{
i
}
"


 
 
i
f
 
n
o
t
 
m
e
s
s
a
g
e
s
_
o
k
(
r
o
w
)
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
i
n
v
a
l
i
d
 
c
o
n
v
e
r
s
a
t
i
o
n
a
l
 
m
e
s
s
a
g
e
s
"
)
;
 
c
o
n
t
i
n
u
e


 
 
m
e
t
a
=
r
o
w
.
g
e
t
(
"
m
e
t
a
d
a
t
a
"
,
{
}
)


 
 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
m
e
t
a
,
d
i
c
t
)
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
m
e
t
a
d
a
t
a
 
m
u
s
t
 
b
e
 
a
n
 
o
b
j
e
c
t
"
)
;
 
c
o
n
t
i
n
u
e


 
 
i
f
 
s
t
r
(
m
e
t
a
.
g
e
t
(
"
c
l
a
s
s
_
c
o
d
e
"
)
)
 
n
o
t
 
i
n
 
C
L
A
S
S
E
S
 
o
r
 
m
e
t
a
.
g
e
t
(
"
s
u
b
j
e
c
t
_
c
o
d
e
"
)
 
n
o
t
 
i
n
 
S
U
B
J
E
C
T
S
 
o
r
 
m
e
t
a
.
g
e
t
(
"
l
a
n
g
u
a
g
e
"
)
 
n
o
t
 
i
n
 
L
A
N
G
U
A
G
E
S
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
i
n
v
a
l
i
d
 
c
l
a
s
s
/
s
u
b
j
e
c
t
/
l
a
n
g
u
a
g
e
"
)


 
 
i
f
 
m
e
t
a
.
g
e
t
(
"
e
x
a
m
p
l
e
_
t
y
p
e
"
)
 
n
o
t
 
i
n
 
T
Y
P
E
S
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
i
n
v
a
l
i
d
 
e
x
a
m
p
l
e
_
t
y
p
e
"
)


 
 
i
f
 
n
o
t
 
s
t
r
(
m
e
t
a
.
g
e
t
(
"
s
o
u
r
c
e
_
e
d
i
t
i
o
n
"
,
"
"
)
)
.
s
t
r
i
p
(
)
 
o
r
 
s
t
r
(
m
e
t
a
.
g
e
t
(
"
s
o
u
r
c
e
_
e
d
i
t
i
o
n
"
,
"
"
)
)
.
s
t
r
i
p
(
)
.
c
a
s
e
f
o
l
d
(
)
 
i
n
 
P
L
A
C
E
H
O
L
D
E
R
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
m
i
s
s
i
n
g
 
v
e
r
i
f
i
e
d
 
s
o
u
r
c
e
 
e
d
i
t
i
o
n
"
)


 
 
i
f
 
m
e
t
a
.
g
e
t
(
"
r
e
v
i
e
w
_
s
t
a
t
u
s
"
)
 
n
o
t
 
i
n
 
{
"
m
a
c
h
i
n
e
_
v
a
l
i
d
a
t
e
d
_
d
r
a
f
t
"
,
"
h
u
m
a
n
_
r
e
v
i
e
w
e
d
"
,
"
a
p
p
r
o
v
e
d
"
}
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
i
n
v
a
l
i
d
 
r
e
v
i
e
w
_
s
t
a
t
u
s
"
)


 
 
i
f
 
r
e
q
u
i
r
e
_
a
p
p
r
o
v
e
d
 
a
n
d
 
m
e
t
a
.
g
e
t
(
"
r
e
v
i
e
w
_
s
t
a
t
u
s
"
)
!
=
"
a
p
p
r
o
v
e
d
"
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
n
o
t
 
a
p
p
r
o
v
e
d
"
)


 
 
i
f
 
n
o
t
 
m
e
t
a
.
g
e
t
(
"
s
o
u
r
c
e
_
i
d
"
)
 
o
r
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
m
e
t
a
.
g
e
t
(
"
s
o
u
r
c
e
_
u
r
l
"
)
,
s
t
r
)
 
o
r
 
n
o
t
 
m
e
t
a
.
g
e
t
(
"
s
o
u
r
c
e
_
u
r
l
"
,
"
"
)
.
s
t
a
r
t
s
w
i
t
h
(
"
h
t
t
p
s
:
/
/
"
)
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
m
i
s
s
i
n
g
/
i
n
v
a
l
i
d
 
s
o
u
r
c
e
 
p
r
o
v
e
n
a
n
c
e
"
)


 
 
i
f
 
m
e
t
a
.
g
e
t
(
"
p
r
o
v
e
n
a
n
c
e
_
t
y
p
e
"
)
 
=
=
 
"
s
y
n
t
h
e
t
i
c
_
c
u
r
r
i
c
u
l
u
m
_
a
l
i
g
n
m
e
n
t
"
:


 
 
 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
m
e
t
a
.
g
e
t
(
"
s
o
u
r
c
e
_
p
a
g
e
s
"
)
,
l
i
s
t
)
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
s
o
u
r
c
e
_
p
a
g
e
s
 
m
u
s
t
 
b
e
 
a
 
l
i
s
t
 
(
e
m
p
t
y
 
i
s
 
v
a
l
i
d
 
f
o
r
 
c
u
r
r
i
c
u
l
u
m
-
a
l
i
g
n
m
e
n
t
-
o
n
l
y
 
d
r
a
f
t
s
)
"
)


 
 
 
i
f
 
m
e
t
a
.
g
e
t
(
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
)
 
i
s
 
n
o
t
 
N
o
n
e
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
s
y
n
t
h
e
t
i
c
 
r
e
c
o
r
d
s
 
m
u
s
t
 
n
o
t
 
c
l
a
i
m
 
a
 
s
o
u
r
c
e
 
P
D
F
 
h
a
s
h
"
)


 
 
e
l
s
e
:


 
 
 
i
f
 
n
o
t
 
r
e
.
f
u
l
l
m
a
t
c
h
(
r
"
[
0
-
9
a
-
f
A
-
F
]
{
6
4
}
"
,
s
t
r
(
m
e
t
a
.
g
e
t
(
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
,
"
"
)
)
)
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
m
i
s
s
i
n
g
/
i
n
v
a
l
i
d
 
s
o
u
r
c
e
 
P
D
F
 
S
H
A
-
2
5
6
"
)


 
 
 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
m
e
t
a
.
g
e
t
(
"
s
o
u
r
c
e
_
p
a
g
e
s
"
)
,
l
i
s
t
)
 
o
r
 
n
o
t
 
m
e
t
a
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
a
g
e
s
"
]
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
m
i
s
s
i
n
g
 
s
o
u
r
c
e
_
p
a
g
e
s
"
)


 
 
e
i
d
=
r
o
w
.
g
e
t
(
"
e
x
a
m
p
l
e
_
i
d
"
)


 
 
i
f
 
n
o
t
 
i
s
i
n
s
t
a
n
c
e
(
e
i
d
,
s
t
r
)
 
o
r
 
n
o
t
 
e
i
d
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
m
i
s
s
i
n
g
 
e
x
a
m
p
l
e
_
i
d
"
)


 
 
e
l
i
f
 
e
i
d
 
i
n
 
i
d
s
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
{
l
a
b
e
l
}
:
 
d
u
p
l
i
c
a
t
e
 
e
x
a
m
p
l
e
_
i
d
 
{
e
i
d
}
"
)


 
 
e
l
s
e
:
 
i
d
s
.
a
d
d
(
e
i
d
)


 
r
e
t
u
r
n
 
e
r
r
o
r
s


d
e
f
 
c
m
d
_
b
u
i
l
d
(
a
:
a
r
g
p
a
r
s
e
.
N
a
m
e
s
p
a
c
e
)
-
>
i
n
t
:


 
r
o
w
s
=
r
e
a
d
_
j
s
o
n
l
(
a
.
i
n
p
u
t
)


 
e
r
r
o
r
s
=
v
a
l
i
d
a
t
e
_
r
o
w
s
(
r
o
w
s
,
r
e
q
u
i
r
e
_
a
p
p
r
o
v
e
d
=
n
o
t
 
a
.
i
n
c
l
u
d
e
_
d
r
a
f
t
s
)


 
i
f
 
e
r
r
o
r
s
:
 
r
a
i
s
e
 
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
(
"
I
n
p
u
t
 
v
a
l
i
d
a
t
i
o
n
 
f
a
i
l
e
d
:
\
n
"
+
"
\
n
"
.
j
o
i
n
(
e
r
r
o
r
s
[
:
5
0
]
)
)


 
r
o
w
s
,
d
r
o
p
p
e
d
=
d
e
d
u
p
l
i
c
a
t
e
(
r
o
w
s
)


 
i
f
 
n
o
t
 
r
o
w
s
:
 
r
a
i
s
e
 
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
(
"
N
o
 
r
e
c
o
r
d
s
 
r
e
m
a
i
n
 
a
f
t
e
r
 
d
e
d
u
p
l
i
c
a
t
i
o
n
.
"
)


 
s
p
l
i
t
s
=
s
p
l
i
t
_
r
o
w
s
(
r
o
w
s
)


 
r
o
o
t
=
a
.
o
u
t
p
u
t
_
d
i
r
;
 
r
o
o
t
.
m
k
d
i
r
(
p
a
r
e
n
t
s
=
T
r
u
e
,
e
x
i
s
t
_
o
k
=
T
r
u
e
)


 
w
r
i
t
e
_
j
s
o
n
l
(
r
o
o
t
/
"
d
a
t
a
s
e
t
_
m
a
s
t
e
r
.
j
s
o
n
l
"
,
r
o
w
s
)


 
f
o
r
 
n
a
m
e
,
i
t
e
m
s
 
i
n
 
s
p
l
i
t
s
.
i
t
e
m
s
(
)
:
 
w
r
i
t
e
_
j
s
o
n
l
(
r
o
o
t
/
f
"
{
n
a
m
e
}
.
j
s
o
n
l
"
,
i
t
e
m
s
)


 
m
a
n
i
f
e
s
t
=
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
1
,
"
d
a
t
a
s
e
t
_
n
a
m
e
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
-
a
i
-
t
u
t
o
r
"
,
"
r
e
c
o
r
d
s
"
:
l
e
n
(
r
o
w
s
)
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
s
_
r
e
m
o
v
e
d
"
:
d
r
o
p
p
e
d
,
"
s
p
l
i
t
s
"
:
{
k
:
l
e
n
(
v
)
 
f
o
r
 
k
,
v
 
i
n
 
s
p
l
i
t
s
.
i
t
e
m
s
(
)
}
,


 
"
c
l
a
s
s
_
s
u
b
j
e
c
t
_
l
a
n
g
u
a
g
e
_
c
o
u
n
t
s
"
:
{
}
,
"
s
p
l
i
t
_
p
o
l
i
c
y
"
:
"
d
e
t
e
r
m
i
n
i
s
t
i
c
 
S
H
A
-
2
5
6
 
a
s
s
i
g
n
m
e
n
t
 
b
y
 
c
l
a
s
s
/
s
u
b
j
e
c
t
/
s
o
u
r
c
e
/
c
h
a
p
t
e
r
 
g
r
o
u
p
;
 
g
r
o
u
p
 
s
t
a
y
s
 
i
n
 
o
n
e
 
s
p
l
i
t
"
,


 
"
r
e
v
i
e
w
_
p
o
l
i
c
y
"
:
"
m
a
c
h
i
n
e
-
v
a
l
i
d
a
t
e
d
 
d
r
a
f
t
s
 
a
r
e
 
e
x
c
l
u
d
e
d
 
u
n
l
e
s
s
 
-
-
i
n
c
l
u
d
e
-
d
r
a
f
t
s
 
i
s
 
e
x
p
l
i
c
i
t
l
y
 
p
a
s
s
e
d
;
 
t
h
i
s
 
f
l
a
g
 
i
s
 
f
o
r
 
c
o
n
t
r
o
l
l
e
d
 
e
x
p
e
r
i
m
e
n
t
s
 
o
n
l
y
"
,


 
"
m
a
s
t
e
r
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
h
a
(
(
r
o
o
t
/
"
d
a
t
a
s
e
t
_
m
a
s
t
e
r
.
j
s
o
n
l
"
)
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
,
"
s
t
a
t
u
s
"
:
"
D
R
A
F
T
_
E
X
P
E
R
I
M
E
N
T
"
 
i
f
 
a
.
i
n
c
l
u
d
e
_
d
r
a
f
t
s
 
e
l
s
e
 
"
A
P
P
R
O
V
E
D
_
O
N
L
Y
"
}


 
f
o
r
 
r
o
w
 
i
n
 
r
o
w
s
:


 
 
m
=
r
o
w
[
"
m
e
t
a
d
a
t
a
"
]
;
 
k
e
y
=
f
"
c
l
a
s
s
-
{
m
[
'
c
l
a
s
s
_
c
o
d
e
'
]
}
/
{
m
[
'
s
u
b
j
e
c
t
_
c
o
d
e
'
]
}
/
{
m
[
'
l
a
n
g
u
a
g
e
'
]
}
"


 
 
m
a
n
i
f
e
s
t
[
"
c
l
a
s
s
_
s
u
b
j
e
c
t
_
l
a
n
g
u
a
g
e
_
c
o
u
n
t
s
"
]
[
k
e
y
]
=
m
a
n
i
f
e
s
t
[
"
c
l
a
s
s
_
s
u
b
j
e
c
t
_
l
a
n
g
u
a
g
e
_
c
o
u
n
t
s
"
]
.
g
e
t
(
k
e
y
,
0
)
+
1


 
(
r
o
o
t
/
"
m
a
n
i
f
e
s
t
.
j
s
o
n
"
)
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
m
a
n
i
f
e
s
t
,
e
n
s
u
r
e
_
a
s
c
i
i
=
F
a
l
s
e
,
i
n
d
e
n
t
=
2
)
+
"
\
n
"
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
i
n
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
m
a
n
i
f
e
s
t
,
e
n
s
u
r
e
_
a
s
c
i
i
=
F
a
l
s
e
,
i
n
d
e
n
t
=
2
)
)


 
r
e
t
u
r
n
 
0


d
e
f
 
c
m
d
_
v
a
l
i
d
a
t
e
(
a
:
a
r
g
p
a
r
s
e
.
N
a
m
e
s
p
a
c
e
)
-
>
i
n
t
:


 
r
o
o
t
=
a
.
d
a
t
a
s
e
t
_
d
i
r
;
 
e
r
r
o
r
s
=
[
]


 
m
a
s
t
e
r
=
r
o
o
t
/
"
d
a
t
a
s
e
t
_
m
a
s
t
e
r
.
j
s
o
n
l
"


 
i
f
 
n
o
t
 
m
a
s
t
e
r
.
e
x
i
s
t
s
(
)
:
 
r
a
i
s
e
 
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
(
f
"
M
i
s
s
i
n
g
 
{
m
a
s
t
e
r
}
"
)


 
r
o
w
s
=
r
e
a
d
_
j
s
o
n
l
(
m
a
s
t
e
r
)
;
 
e
r
r
o
r
s
+
=
v
a
l
i
d
a
t
e
_
r
o
w
s
(
r
o
w
s
,
r
e
q
u
i
r
e
_
a
p
p
r
o
v
e
d
=
a
.
r
e
q
u
i
r
e
_
a
p
p
r
o
v
e
d
)


 
s
p
l
i
t
_
i
d
s
=
{
}
;
 
s
p
l
i
t
_
g
r
o
u
p
s
=
{
}


 
f
o
r
 
n
a
m
e
 
i
n
 
(
"
t
r
a
i
n
"
,
"
v
a
l
i
d
a
t
i
o
n
"
,
"
t
e
s
t
"
)
:


 
 
p
=
r
o
o
t
/
f
"
{
n
a
m
e
}
.
j
s
o
n
l
"


 
 
i
f
 
n
o
t
 
p
.
e
x
i
s
t
s
(
)
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
M
i
s
s
i
n
g
 
s
p
l
i
t
 
f
i
l
e
 
{
p
}
"
)
;
 
c
o
n
t
i
n
u
e


 
 
p
a
r
t
=
r
e
a
d
_
j
s
o
n
l
(
p
)
;
 
s
p
l
i
t
_
i
d
s
[
n
a
m
e
]
=
{
r
.
g
e
t
(
"
e
x
a
m
p
l
e
_
i
d
"
)
 
f
o
r
 
r
 
i
n
 
p
a
r
t
}


 
 
s
p
l
i
t
_
g
r
o
u
p
s
[
n
a
m
e
]
=
{
"
|
"
.
j
o
i
n
(
s
t
r
(
r
.
g
e
t
(
"
m
e
t
a
d
a
t
a
"
,
{
}
)
.
g
e
t
(
k
,
"
"
)
)
 
f
o
r
 
k
 
i
n
 
(
"
c
l
a
s
s
_
c
o
d
e
"
,
"
s
u
b
j
e
c
t
_
c
o
d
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
i
d
"
,
"
c
h
a
p
t
e
r
_
c
o
d
e
"
)
)
 
f
o
r
 
r
 
i
n
 
p
a
r
t
}


 
 
e
r
r
o
r
s
+
=
 
[
f
"
{
n
a
m
e
}
:
 
{
e
}
"
 
f
o
r
 
e
 
i
n
 
v
a
l
i
d
a
t
e
_
r
o
w
s
(
p
a
r
t
,
r
e
q
u
i
r
e
_
a
p
p
r
o
v
e
d
=
a
.
r
e
q
u
i
r
e
_
a
p
p
r
o
v
e
d
)
]


 
e
x
p
e
c
t
e
d
_
i
d
s
=
{
r
.
g
e
t
(
"
e
x
a
m
p
l
e
_
i
d
"
)
 
f
o
r
 
r
 
i
n
 
r
o
w
s
}


 
a
c
t
u
a
l
_
i
d
s
=
s
e
t
(
)
.
u
n
i
o
n
(
*
s
p
l
i
t
_
i
d
s
.
v
a
l
u
e
s
(
)
)
 
i
f
 
s
p
l
i
t
_
i
d
s
 
e
l
s
e
 
s
e
t
(
)


 
i
f
 
e
x
p
e
c
t
e
d
_
i
d
s
 
!
=
 
a
c
t
u
a
l
_
i
d
s
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
s
p
l
i
t
/
m
a
s
t
e
r
 
m
i
s
m
a
t
c
h
:
 
{
l
e
n
(
e
x
p
e
c
t
e
d
_
i
d
s
-
a
c
t
u
a
l
_
i
d
s
)
}
 
m
i
s
s
i
n
g
 
a
n
d
 
{
l
e
n
(
a
c
t
u
a
l
_
i
d
s
-
e
x
p
e
c
t
e
d
_
i
d
s
)
}
 
u
n
e
x
p
e
c
t
e
d
 
I
D
s
"
)


 
f
o
r
 
x
,
y
 
i
n
 
(
(
"
t
r
a
i
n
"
,
"
v
a
l
i
d
a
t
i
o
n
"
)
,
(
"
t
r
a
i
n
"
,
"
t
e
s
t
"
)
,
(
"
v
a
l
i
d
a
t
i
o
n
"
,
"
t
e
s
t
"
)
)
:


 
 
o
v
e
r
l
a
p
=
s
p
l
i
t
_
i
d
s
.
g
e
t
(
x
,
s
e
t
(
)
)
&
s
p
l
i
t
_
i
d
s
.
g
e
t
(
y
,
s
e
t
(
)
)


 
 
i
f
 
o
v
e
r
l
a
p
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
s
p
l
i
t
 
l
e
a
k
a
g
e
:
 
{
x
}
/
{
y
}
 
s
h
a
r
e
 
{
l
e
n
(
o
v
e
r
l
a
p
)
}
 
e
x
a
m
p
l
e
 
I
D
s
"
)


 
 
g
r
o
u
p
_
o
v
e
r
l
a
p
=
s
p
l
i
t
_
g
r
o
u
p
s
.
g
e
t
(
x
,
s
e
t
(
)
)
&
s
p
l
i
t
_
g
r
o
u
p
s
.
g
e
t
(
y
,
s
e
t
(
)
)


 
 
i
f
 
g
r
o
u
p
_
o
v
e
r
l
a
p
:
 
e
r
r
o
r
s
.
a
p
p
e
n
d
(
f
"
s
o
u
r
c
e
/
c
h
a
p
t
e
r
 
l
e
a
k
a
g
e
:
 
{
x
}
/
{
y
}
 
s
h
a
r
e
 
{
l
e
n
(
g
r
o
u
p
_
o
v
e
r
l
a
p
)
}
 
g
r
o
u
p
s
"
)


 
i
f
 
e
r
r
o
r
s
:


 
 
p
r
i
n
t
(
"
\
n
"
.
j
o
i
n
(
e
r
r
o
r
s
[
:
1
0
0
]
)
,
f
i
l
e
=
s
y
s
.
s
t
d
e
r
r
)
;
 
r
e
t
u
r
n
 
1


 
p
r
i
n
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
v
a
l
i
d
"
:
T
r
u
e
,
"
r
e
c
o
r
d
s
"
:
l
e
n
(
r
o
w
s
)
,
"
s
p
l
i
t
s
"
:
{
k
:
l
e
n
(
v
)
 
f
o
r
 
k
,
v
 
i
n
 
s
p
l
i
t
_
i
d
s
.
i
t
e
m
s
(
)
}
}
,
i
n
d
e
n
t
=
2
)
)


 
r
e
t
u
r
n
 
0


d
e
f
 
m
a
i
n
(
)
-
>
i
n
t
:


 
p
=
a
r
g
p
a
r
s
e
.
A
r
g
u
m
e
n
t
P
a
r
s
e
r
(
d
e
s
c
r
i
p
t
i
o
n
=
_
_
d
o
c
_
_
)
;
 
s
u
b
=
p
.
a
d
d
_
s
u
b
p
a
r
s
e
r
s
(
d
e
s
t
=
"
c
o
m
m
a
n
d
"
,
r
e
q
u
i
r
e
d
=
T
r
u
e
)


 
g
=
s
u
b
.
a
d
d
_
p
a
r
s
e
r
(
"
g
e
n
e
r
a
t
e
"
)
;
 
g
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
i
n
p
u
t
-
d
i
r
"
,
t
y
p
e
=
P
a
t
h
,
d
e
f
a
u
l
t
=
P
a
t
h
(
"
p
r
i
v
a
t
e
-
r
e
v
i
e
w
"
)
)
;
 
g
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
o
u
t
p
u
t
"
,
t
y
p
e
=
P
a
t
h
,
d
e
f
a
u
l
t
=
P
a
t
h
(
"
d
a
t
a
/
a
i
-
t
r
a
i
n
i
n
g
/
g
e
n
e
r
a
t
e
d
/
d
r
a
f
t
s
.
j
s
o
n
l
"
)
)
;
 
g
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
t
a
r
g
e
t
"
,
t
y
p
e
=
i
n
t
,
d
e
f
a
u
l
t
=
2
5
0
0
0
)
;
 
g
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
b
a
t
c
h
-
s
i
z
e
"
,
t
y
p
e
=
i
n
t
,
d
e
f
a
u
l
t
=
5
)
;
 
g
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
m
a
x
-
a
p
i
-
c
a
l
l
s
"
,
t
y
p
e
=
i
n
t
,
d
e
f
a
u
l
t
=
5
0
0
0
)
;
 
g
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
p
r
o
v
i
d
e
r
"
,
c
h
o
i
c
e
s
=
(
"
o
l
l
a
m
a
"
,
"
o
p
e
n
a
i
-
c
o
m
p
a
t
i
b
l
e
"
)
,
d
e
f
a
u
l
t
=
o
s
.
g
e
t
e
n
v
(
"
Q
U
A
N
T
A
E
D
G
E
_
T
R
A
I
N
I
N
G
_
P
R
O
V
I
D
E
R
"
,
"
o
l
l
a
m
a
"
)
)
;
 
g
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
e
n
d
p
o
i
n
t
"
,
d
e
f
a
u
l
t
=
"
"
)
;
 
g
.
a
d
d
_
a
r
g
u
m
e
n
t
(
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
d
e
f
a
u
l
t
=
"
"
)
;
 
g
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
g
e
n
e
r
a
t
e
"
,
a
c
t
i
o
n
=
"
s
t
o
r
e
_
t
r
u
e
"
)
;
 
g
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
c
o
n
f
i
r
m
-
e
x
t
e
r
n
a
l
-
p
r
o
c
e
s
s
i
n
g
"
,
a
c
t
i
o
n
=
"
s
t
o
r
e
_
t
r
u
e
"
)
;
 
g
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
c
o
m
m
i
t
-
a
n
d
-
p
u
s
h
"
,
a
c
t
i
o
n
=
"
s
t
o
r
e
_
t
r
u
e
"
,
h
e
l
p
=
"
c
o
m
m
i
t
 
o
n
l
y
 
t
h
e
 
g
e
n
e
r
a
t
e
d
 
J
S
O
N
L
 
f
i
l
e
 
a
n
d
 
p
u
s
h
 
i
t
 
t
o
 
o
r
i
g
i
n
/
m
a
i
n
 
a
f
t
e
r
 
g
e
n
e
r
a
t
i
o
n
;
 
r
e
q
u
i
r
e
s
 
a
 
c
l
e
a
n
,
 
s
y
n
c
e
d
 
l
o
c
a
l
 
m
a
i
n
"
)
;
 
g
.
s
e
t
_
d
e
f
a
u
l
t
s
(
f
u
n
c
=
c
m
d
_
g
e
n
e
r
a
t
e
)


 
b
=
s
u
b
.
a
d
d
_
p
a
r
s
e
r
(
"
b
u
i
l
d
"
)
;
 
b
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
i
n
p
u
t
"
,
t
y
p
e
=
P
a
t
h
,
d
e
f
a
u
l
t
=
P
a
t
h
(
"
d
a
t
a
/
a
i
-
t
r
a
i
n
i
n
g
/
g
e
n
e
r
a
t
e
d
/
d
r
a
f
t
s
.
j
s
o
n
l
"
)
)
;
 
b
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
o
u
t
p
u
t
-
d
i
r
"
,
t
y
p
e
=
P
a
t
h
,
d
e
f
a
u
l
t
=
P
a
t
h
(
"
d
a
t
a
/
a
i
-
t
r
a
i
n
i
n
g
/
d
a
t
a
s
e
t
s
"
)
)
;
 
b
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
i
n
c
l
u
d
e
-
d
r
a
f
t
s
"
,
a
c
t
i
o
n
=
"
s
t
o
r
e
_
t
r
u
e
"
)
;
 
b
.
s
e
t
_
d
e
f
a
u
l
t
s
(
f
u
n
c
=
c
m
d
_
b
u
i
l
d
)


 
v
=
s
u
b
.
a
d
d
_
p
a
r
s
e
r
(
"
v
a
l
i
d
a
t
e
"
)
;
 
v
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
d
a
t
a
s
e
t
-
d
i
r
"
,
t
y
p
e
=
P
a
t
h
,
d
e
f
a
u
l
t
=
P
a
t
h
(
"
d
a
t
a
/
a
i
-
t
r
a
i
n
i
n
g
/
d
a
t
a
s
e
t
s
"
)
)
;
 
v
.
a
d
d
_
a
r
g
u
m
e
n
t
(
"
-
-
r
e
q
u
i
r
e
-
a
p
p
r
o
v
e
d
"
,
a
c
t
i
o
n
=
"
s
t
o
r
e
_
t
r
u
e
"
)
;
 
v
.
s
e
t
_
d
e
f
a
u
l
t
s
(
f
u
n
c
=
c
m
d
_
v
a
l
i
d
a
t
e
)


 
a
=
p
.
p
a
r
s
e
_
a
r
g
s
(
)


 
t
r
y
:
r
e
t
u
r
n
 
a
.
f
u
n
c
(
a
)


 
e
x
c
e
p
t
 
(
O
S
E
r
r
o
r
,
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
j
s
o
n
.
J
S
O
N
D
e
c
o
d
e
E
r
r
o
r
)
 
a
s
 
e
:
 
p
r
i
n
t
(
f
"
E
R
R
O
R
:
 
{
e
}
"
,
f
i
l
e
=
s
y
s
.
s
t
d
e
r
r
)
;
 
r
e
t
u
r
n
 
2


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
 
r
a
i
s
e
 
S
y
s
t
e
m
E
x
i
t
(
m
a
i
n
(
)
)

