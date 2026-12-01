"""Unit tests of the Valle Norte tenant guard (no database needed).

    python3 -m unittest discover -s scripts/demo/valle_norte -p 'test_*.py'
"""
import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import sql_guard  # noqa: E402

SEEDS = pathlib.Path(__file__).resolve().parents[3] / "supabase" / "seeds"


def wrap(sql):
    return f"BEGIN;\n{sql}\nCOMMIT;\n"


class RealSeedsAreAccepted(unittest.TestCase):
    def test_each_seed_passes_and_is_instrumented(self):
        for name in ("valle_norte_demo_seed.sql", "valle_norte_demo_history.sql", "valle_norte_demo_live.sql"):
            with self.subTest(name=name):
                text = (SEEDS / name).read_text()
                verdicts = sql_guard.check(text)
                self.assertTrue(all(v.ok for v in verdicts))
                instrumented = sql_guard.instrument(text)
                self.assertEqual(instrumented.count("DO $vn_guard$"), 1)
                self.assertLess(instrumented.index("DO $vn_guard$"), instrumented.rindex("COMMIT;"))

    def test_the_verify_block_is_not_subject_to_the_guard_but_never_written_by_the_seed(self):
        self.assertNotIn("vn_guard", (SEEDS / "valle_norte_demo_seed.sql").read_text())


class CraftedStatementsAreRefused(unittest.TestCase):
    def refused(self, sql, fragment=None, wrapped=True):
        with self.assertRaises(sql_guard.GuardRefusal) as caught:
            sql_guard.check(wrap(sql) if wrapped else sql)
        if fragment:
            self.assertIn(fragment.lower(), str(caught.exception).lower())

    def accepted(self, sql):
        return sql_guard.check(wrap(sql))

    # UPDATE / DELETE
    def test_update_without_where(self):
        self.refused("UPDATE tms.trip SET notes = 'x';", "without WHERE")

    def test_update_of_another_tenant(self):
        self.refused("UPDATE tms.trip SET notes = 'x' WHERE company_id = (SELECT id FROM tms.company "
                     "WHERE code = 'QAS-OTRO');", "QAS-VALLE-NORTE")

    def test_update_with_or_true(self):
        self.refused("UPDATE tms.trip t SET notes = 'x' FROM tms.company c WHERE c.id = t.company_id "
                     "AND c.code = 'QAS-VALLE-NORTE' OR true;", "OR")

    def test_update_with_negated_anchor(self):
        self.refused("UPDATE tms.trip t SET notes = 'x' FROM tms.company c WHERE c.id = t.company_id "
                     "AND c.code <> 'QAS-VALLE-NORTE';")

    def test_update_moving_rows_between_tenants(self):
        self.refused("UPDATE tms.trip t SET company_id = c.id FROM tms.company c WHERE c.code = 'QAS-VALLE-NORTE';",
                     "tenants")

    def test_update_scoped_to_valle_norte_is_accepted(self):
        self.accepted("UPDATE tms.trip t SET notes = 'x' FROM tms.company c WHERE c.id = t.company_id "
                      "AND c.code = 'QAS-VALLE-NORTE';")

    def test_delete_anywhere(self):
        self.refused("DELETE FROM tms.transport_order;", "without WHERE")
        self.refused("DELETE FROM tms.transport_order WHERE status = 'DRAFT';", "QAS-VALLE-NORTE")

    def test_update_of_app_users_outside_the_demo(self):
        self.refused("UPDATE tms.app_user u SET full_name = 'x' WHERE u.email IN ('admin@vallenorte.example', "
                     "'jefe@cliente-real.pe');")
        self.accepted("UPDATE tms.app_user u SET full_name = 'x' WHERE u.email IN ('admin@vallenorte.example');")

    # DDL and the rest
    def test_ddl(self):
        for sql in ("DROP TABLE tms.trip;", "ALTER TABLE tms.trip ADD COLUMN x int;", "TRUNCATE tms.trip;",
                    "CREATE TABLE tms.x (id int);", "GRANT ALL ON tms.trip TO anon;", "COMMENT ON TABLE tms.trip IS 'x';",
                    "CREATE INDEX ON tms.trip (notes);", "SELECT 1 INTO tms.copy_of_trip;"):
            with self.subTest(sql=sql):
                self.refused(sql)

    def test_flyway_history(self):
        self.refused("INSERT INTO tms.flyway_schema_history (version) SELECT '999' FROM tms.company c "
                     "WHERE c.code = 'QAS-VALLE-NORTE';", "migration history")
        self.refused("UPDATE tms.flyway_schema_history SET success = false WHERE version = '93';")

    def test_other_schemas(self):
        self.refused("INSERT INTO auth.users (email) VALUES ('x@vallenorte.example') ON CONFLICT DO NOTHING;", "tms")
        self.refused("INSERT INTO trip (notes) VALUES ('x');", "schema-qualified")

    def test_global_catalogue_without_on_conflict_do_nothing(self):
        self.refused("INSERT INTO tms.app_user (email, full_name) VALUES ('x@vallenorte.example', 'x');", "DO NOTHING")
        self.refused("INSERT INTO tms.app_user (email, full_name) VALUES ('x@vallenorte.example', 'x') "
                     "ON CONFLICT (email) DO UPDATE SET full_name = 'y';", "DO NOTHING")
        self.refused("INSERT INTO tms.role (code, name) VALUES ('ROOT', 'x') ON CONFLICT DO NOTHING;")
        self.refused("INSERT INTO tms.app_user (email, full_name) VALUES ('ceo@empresa-real.pe', 'x') "
                     "ON CONFLICT DO NOTHING;", ".example")

    def test_insert_into_a_tenant_table_without_anchor(self):
        self.refused("INSERT INTO tms.zone (company_id, code, name) SELECT id, 'Z', 'Z' FROM tms.company;",
                     "QAS-VALLE-NORTE")

    def test_upsert_whose_conflict_target_lacks_company(self):
        self.refused("INSERT INTO tms.tracking_widget (company_id, widget_key) SELECT c.id, 'k' FROM tms.company c "
                     "WHERE c.code = 'QAS-VALLE-NORTE' ON CONFLICT (widget_key) DO UPDATE SET enabled = true;",
                     "company_id")

    def test_data_modifying_cte(self):
        self.refused("WITH gone AS (DELETE FROM tms.trip RETURNING id) INSERT INTO tms.zone (company_id, code, name) "
                     "SELECT c.id, 'Z', 'Z' FROM tms.company c WHERE c.code = 'QAS-VALLE-NORTE';")

    def test_dynamic_sql_and_procedures(self):
        self.refused("DO $$ BEGIN EXECUTE 'DELETE FROM tms.trip'; END $$;", "EXECUTE")
        self.refused("CALL tms.purge();")
        self.refused("SELECT tms.purge_company('x');", "tms.purge_company")
        self.refused("SELECT pg_terminate_backend(1);", "pg_terminate_backend")
        self.refused("SELECT set_config('search_path', 'public', false);", "set_config")
        self.refused("SET search_path = public;")

    def test_do_block_rules(self):
        self.refused("DO $$ DECLARE v_company uuid; BEGIN SELECT id INTO v_company FROM tms.company "
                     "WHERE code = 'QAS-OTRO'; UPDATE tms.trip SET notes = 'x' WHERE company_id = v_company; END $$;",
                     "v_company")
        self.refused("DO $$ DECLARE v_company uuid; BEGIN SELECT c.id INTO v_company FROM tms.company c "
                     "WHERE c.code = 'QAS-VALLE-NORTE'; UPDATE tms.trip SET notes = 'x' WHERE id = v_other; END $$;")
        self.refused("DO $$ DECLARE v_company uuid; BEGIN SELECT c.id INTO v_company FROM tms.company c "
                     "WHERE c.code = 'QAS-VALLE-NORTE'; v_company := gen_random_uuid(); END $$;", "v_company")
        self.refused("DO $$ DECLARE v_company uuid; BEGIN SELECT c.id INTO v_company FROM tms.company c "
                     "WHERE c.code = 'QAS-VALLE-NORTE'; BEGIN NULL; EXCEPTION WHEN others THEN NULL; END; END $$;",
                     "exception")
        self.accepted("DO $$ DECLARE v_company uuid; v_x uuid; BEGIN SELECT c.id INTO v_company FROM tms.company c "
                      "WHERE c.code = 'QAS-VALLE-NORTE'; INSERT INTO tms.zone (company_id, code, name) "
                      "VALUES (v_company, 'Z', 'Z') RETURNING id INTO v_x; UPDATE tms.zone SET name = 'Y' "
                      "WHERE id = v_x; END $$;")

    def test_psql_escapes(self):
        self.refused("\\! rm -rf /", "meta-command", wrapped=False)
        self.refused("\\i other.sql", "meta-command", wrapped=False)
        self.refused("\\set x 'DELETE FROM tms.trip'", "meta-command", wrapped=False)
        self.refused("SELECT :evil;", "psql variable")

    def test_writes_outside_a_transaction(self):
        self.refused("INSERT INTO tms.zone (company_id, code, name) SELECT c.id, 'Z', 'Z' FROM tms.company c "
                     "WHERE c.code = 'QAS-VALLE-NORTE';", "BEGIN", wrapped=False)

    def test_open_transaction_at_the_end(self):
        self.refused("BEGIN;\nSELECT 1;\n", "open transaction", wrapped=False)


if __name__ == "__main__":
    unittest.main()
