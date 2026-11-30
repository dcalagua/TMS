-- ============================================================================
-- V90 - Close what the Supabase security advisor flags in the public schema
-- ============================================================================
-- V1 enables PostGIS `WITH SCHEMA public` when the project does not already have it. On a hosted
-- Supabase project the public schema is the one the Data API exposes, so two PostGIS objects end up
-- reachable by the anonymous and signed-in API roles (advisor findings observed 2026-11-30 on QAS):
--
--   * public.spatial_ref_sys has row level security disabled (lint 0013, level ERROR);
--   * public.st_estimatedextent(...) is SECURITY DEFINER and executable by anon / authenticated
--     (lints 0028 / 0029).
--
-- TMS never reaches either through the Data API (ADR-004: the browser uses Supabase for auth only),
-- so nothing legitimate loses access:
--
--   1. spatial_ref_sys gets RLS with one read policy for the runtime role tms_app (ADR-005). The
--      table owner bypasses RLS as before, and so do roles with BYPASSRLS; anon and authenticated
--      read zero rows. PostGIS functions called by tms_app still resolve SRIDs through the policy.
--   2. EXECUTE on every st_estimatedextent overload is revoked from anon, authenticated and PUBLIC.
--
-- Every step is guarded: a role or object that does not exist (local PostgreSQL, Testcontainers,
-- PostGIS installed in another schema) is skipped, and a step the migrating user is not allowed to
-- take (the object belongs to a platform role) is reported with a NOTICE instead of failing the
-- deployment. Moving PostGIS out of public (lint 0014) is not attempted here: it relocates objects
-- the platform owns and is an operations decision, recorded in the deployment checklist.
-- ============================================================================

DO $$
DECLARE
    fn regprocedure;
    api_role text;
BEGIN
    -- 1. spatial_ref_sys: RLS on, readable by the runtime role only.
    IF to_regclass('public.spatial_ref_sys') IS NOT NULL THEN
        BEGIN
            ALTER TABLE public.spatial_ref_sys ENABLE ROW LEVEL SECURITY;
            IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'tms_app')
               AND NOT EXISTS (SELECT 1 FROM pg_policies
                                WHERE schemaname = 'public' AND tablename = 'spatial_ref_sys'
                                  AND policyname = 'p_spatial_ref_sys_runtime_read') THEN
                CREATE POLICY p_spatial_ref_sys_runtime_read ON public.spatial_ref_sys
                    FOR SELECT TO tms_app USING (true);
            END IF;
            RAISE NOTICE 'tms: row level security enabled on public.spatial_ref_sys';
        EXCEPTION WHEN insufficient_privilege THEN
            RAISE NOTICE 'tms: not the owner of public.spatial_ref_sys; RLS left to operations';
        END;
    END IF;

    -- 2. st_estimatedextent: no execution from the API roles.
    FOR fn IN
        SELECT p.oid::regprocedure
          FROM pg_proc p
          JOIN pg_namespace n ON n.oid = p.pronamespace
         WHERE n.nspname = 'public' AND p.proname = 'st_estimatedextent'
    LOOP
        BEGIN
            EXECUTE format('REVOKE EXECUTE ON FUNCTION %s FROM PUBLIC', fn);
            FOREACH api_role IN ARRAY ARRAY['anon', 'authenticated']
            LOOP
                IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = api_role) THEN
                    EXECUTE format('REVOKE EXECUTE ON FUNCTION %s FROM %I', fn, api_role);
                END IF;
            END LOOP;
            RAISE NOTICE 'tms: revoked API execution of %', fn;
        EXCEPTION WHEN insufficient_privilege THEN
            RAISE NOTICE 'tms: cannot revoke on % (not the owner); left to operations', fn;
        END;
    END LOOP;
END;
$$;
