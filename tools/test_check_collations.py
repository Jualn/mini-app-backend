import tempfile
import unittest
from pathlib import Path

from check_collations import DEFAULT, EXACT, Inventory, comparisons, ddl_errors, migration_errors


class CollationTest(unittest.TestCase):
    def test_table_options_must_be_explicit(self):
        for options in ('', 'DEFAULT CHARSET=utf8mb4', 'COLLATE=utf8mb4_bin',
                        "COMMENT='CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin'"):
            self.assertTrue(list(ddl_errors(f'CREATE TABLE t (id INT) {options};')))
        for rule in (DEFAULT, EXACT):
            sql = f'CREATE TABLE IF NOT EXISTS t (id INT) DEFAULT CHARACTER SET utf8mb4 COLLATE {rule};'
            self.assertFalse(list(ddl_errors(sql)))

    def test_media_join_needs_both_compatibility_and_exact_identity(self):
        start = 'SELECT a.id FROM media_attachment AS a LEFT JOIN media_upload_record u ON '
        equality = 'a.object_key = u.object_key'
        compatible = equality + ' COLLATE ' + DEFAULT
        exact = 'BINARY u.object_key = BINARY a.object_key'
        for rule in (DEFAULT, 'utf8mb4_unicode_ci'):
            columns = {'media_attachment.object_key': rule, 'media_upload_record.object_key': DEFAULT}
            for predicate in (equality, compatible, equality + ' AND ' + exact):
                self.assertTrue(list(comparisons(start + predicate, columns)))
            for predicate in (exact, compatible + ' AND ' + exact):
                self.assertFalse(list(comparisons(start + predicate, columns)))

    def test_aliases_and_assignments(self):
        columns = {'a.id': DEFAULT, 'b.ref': EXACT}
        self.assertTrue(list(comparisons('SELECT * FROM a x JOIN b y ON x.id=y.ref', columns)))
        self.assertFalse(list(comparisons('UPDATE a x JOIN b y ON x.n=y.n SET x.id=y.ref', columns)))
        self.assertFalse(list(comparisons('SELECT * FROM a x JOIN b y ON x.id=y.ref COLLATE ' + EXACT, columns)))

    def test_existing_legacy_column_can_remain_but_not_spread(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'snapshot.tsv'
            text = (f'schema\ttest\t{DEFAULT}\t{DEFAULT}\t8.4\nmigration\t1\tV1__x.sql\t42\t1\n'
                    f'table\tt\t{DEFAULT}\ncolumn\tt\tid\tascii_general_ci\tchar(8)\n')
            path.write_text(text, encoding='utf-8')
            with self.assertRaises(ValueError):
                Inventory(path)
            path.write_text(text + 'end\ttest\n', encoding='utf-8')
            before, after = Inventory(path), Inventory(path)
            self.assertFalse(list(migration_errors(before, after)))
            after.columns['t.name'] = 'utf8mb4_unicode_ci'
            self.assertTrue(list(migration_errors(before, after)))
            after.columns.pop('t.name')
            after.columns.update({'person_profile.id': EXACT, 't.person_id': DEFAULT, 't.object_key': DEFAULT})
            self.assertEqual(2, len(list(migration_errors(before, after))))
            after.columns.update({'t.person_id': EXACT, 't.object_key': 'ascii_bin'})
            self.assertFalse(list(migration_errors(before, after)))


if __name__ == '__main__':
    unittest.main()
