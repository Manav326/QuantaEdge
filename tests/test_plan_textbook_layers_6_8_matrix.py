import unittest

from scripts.plan_textbook_layers_6_8_matrix import plan_sources


class PlanTextbookLayers68MatrixTests(unittest.TestCase):
    def test_all_classes_create_sixteen_whole_book_jobs(self):
        rows = plan_sources("all")
        self.assertEqual(16, len(rows))
        self.assertEqual(16, len({row["book_id"] for row in rows}))
        self.assertEqual({6: 4, 7: 6, 8: 6}, {
            grade: sum(row["class_no"] == str(grade) for row in rows)
            for grade in (6, 7, 8)
        })

    def test_each_class_has_both_language_editions_and_all_subject_books(self):
        rows = plan_sources("all")
        for grade, expected in ((6, 4), (7, 6), (8, 6)):
            selected = [row for row in rows if row["class_no"] == str(grade)]
            self.assertEqual(expected, len(selected))
            languages = {
                "english" if "english" in row["book_id"] else "hindi"
                for row in selected
            }
            self.assertEqual({"english", "hindi"}, languages)

    def test_single_class_scope_selects_exact_whole_book_count(self):
        self.assertEqual(4, len(plan_sources("6")))
        self.assertEqual(6, len(plan_sources("7")))
        self.assertEqual(6, len(plan_sources("8")))

    def test_unknown_class_scope_is_rejected(self):
        with self.assertRaisesRegex(ValueError, "class scope"):
            plan_sources("9")

    def test_rows_preserve_canonical_source_book_ids_and_slugs(self):
        rows = plan_sources("all")
        self.assertTrue(all(row["book_id"].startswith("ncert-c") for row in rows))
        self.assertTrue(all(row["book_slug"].startswith("class") for row in rows))
        self.assertTrue(all(isinstance(row["class_no"], str) for row in rows))


    def test_exact_source_book_selection_returns_one_edition(self):
        rows = plan_sources("7", "ncert-c7-hindi-ghgp2")
        self.assertEqual(1, len(rows))
        self.assertEqual("ncert-c7-hindi-ghgp2", rows[0]["book_id"])
        self.assertEqual("class7-hi-maths-part2-5262dc75", rows[0]["book_slug"])

    def test_source_book_must_match_selected_class(self):
        with self.assertRaisesRegex(ValueError, "not part of the selected class scope"):
            plan_sources("7", "ncert-c8-english-hecu1")

    def test_all_source_books_remain_default_for_class_scope(self):
        self.assertEqual(6, len(plan_sources("7", "all")))


if __name__ == "__main__":
    unittest.main()
