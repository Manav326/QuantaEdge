from __future__ import annotations

import sys
import unittest
from pathlib import Path

SCRIPTS = Path(__file__).resolve().parents[1] / "scripts"
sys.path.insert(0, str(SCRIPTS))

from extract_tre_source_questions import _split_block_questions  # noqa: E402


class TreQuestionBlockGeometryTests(unittest.TestCase):
    def test_numbered_statements_inside_q108_do_not_split_into_questions(self):
        statements = """1.
It is not possible to combine two or more files opening mode in open( ) method.
2.
It is possible to combine two or more files opening mode in open( ) method.
3.
ios::in and ios::out are input and output file opening modes respectively.
"""
        preamble, questions = _split_block_questions(
            statements, "TRE 1.0", block_x=107.7, question_column_origin=72.2
        )
        self.assertEqual(statements, preamble)
        self.assertEqual([], questions)

    def test_real_unprefixed_question_at_column_margin_is_still_recognized(self):
        question = """108.
Which of the following statements is/are correct?
"""
        preamble, questions = _split_block_questions(
            question, "TRE 1.0", block_x=72.2, question_column_origin=72.2
        )
        self.assertEqual("", preamble)
        self.assertEqual(1, len(questions))
        self.assertEqual(("108", 108, "", question), questions[0])

    def test_question_after_passage_text_at_column_margin_is_still_recognized(self):
        block = """Read the following passage and answer the question.
108. Which of the following statements is/are correct?
"""
        preamble, questions = _split_block_questions(
            block, "TRE 1.0", block_x=72.2, question_column_origin=72.2
        )
        self.assertIn("Read the following passage", preamble)
        self.assertEqual(1, len(questions))
        self.assertEqual(108, questions[0][1])

    def test_prefixed_language_question_identity_is_not_rejected_by_body_indent(self):
        question = """E-1.
Choose the correct English usage.
"""
        preamble, questions = _split_block_questions(
            question, "TRE 3.0", block_x=348.6, question_column_origin=313.2
        )
        self.assertEqual("", preamble)
        self.assertEqual(1, len(questions))
        self.assertEqual(("E-1", 1, "E", question), questions[0])


    def test_numbered_cpp_source_lines_inside_q83_do_not_split_the_question(self):
        code_question = """83.
What is the value of ‘p’ in the following C++ code snippet?
1.
#include <iostream>
2.
using namespace std;
3.
int main()
4.
{
5.
int p;
6.
bool a=true;
7.
bool b=false;
8.
int x=10;
9.
int y=5;
10.
p=((x|y)+(a+b));
11. cout<<p;
12. return 0;
13. }
(A)
12
(B)
16
(C)
2
(D) More than one of the above
(E) None of the above
"""
        # The question number is at the column margin; code line numbers are indented.
        line_x = [
            79.5, 107.7, 107.7, 107.7, 107.7, 107.7, 107.7,
            107.7, 107.7, 107.7, 107.7, 107.7, 107.7, 107.7,
            107.7, 107.7, 107.7, 107.7, 107.7, 107.7, 107.7,
            107.7, 107.7, 107.7, 107.7, 107.7, 107.7, 107.7,
            107.7,
        ]
        preamble, questions = _split_block_questions(
            code_question, "TRE 2.0", block_x=79.5,
            question_column_origin=79.5, line_x_positions=line_x,
        )
        self.assertEqual("", preamble)
        self.assertEqual(1, len(questions))
        self.assertEqual(83, questions[0][1])
        self.assertIn("#include <iostream>", questions[0][3])
        self.assertIn("(E) None of the above", questions[0][3])

if __name__ == "__main__":
    unittest.main()
