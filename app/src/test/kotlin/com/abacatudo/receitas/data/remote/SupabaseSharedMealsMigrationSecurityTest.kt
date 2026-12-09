package com.abacatudo.receitas.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SupabaseSharedMealsMigrationSecurityTest {

    private fun resolveMigrationFile(): File {
        val relative = "supabase/migrations/20261209180000_shared_meal_details.sql"
        val candidates = listOf(
            File(relative),
            File("../$relative"),
        )
        return candidates.firstOrNull { it.exists() } ?: error("Migration SQL not found: $relative")
    }

    @Test
    fun `additive shared meals migration defines schema, constraints, drops old signatures and sanitizes safely`() {
        val sql = resolveMigrationFile().readText(Charsets.UTF_8)
        val lower = sql.lowercase()

        assertTrue(lower.contains("alter table public.social_profiles"))
        assertTrue(lower.contains("add column if not exists share_meals boolean not null default true"))
        assertTrue(lower.contains("alter table public.shared_results"))
        assertTrue(lower.contains("add column if not exists meals_json jsonb not null default '[]'::jsonb"))
        assertTrue(lower.contains("shared_results_meals_json_valid"))
        assertTrue(lower.contains("create or replace function private.sanitize_shared_meals("))
        assertTrue(lower.contains("revoke all on function private.sanitize_shared_meals(jsonb, boolean, boolean) from public, anon, authenticated"))

        // Prevent ambiguous PostgREST RPC overloading
        assertTrue(
            lower.contains(
                "drop function if exists public.update_social_profile(\n    text, text, text, boolean, boolean, boolean, boolean, boolean, boolean, jsonb\n)",
            ),
        )
        assertTrue(
            lower.contains(
                "drop function if exists public.upsert_shared_result(\n    date, integer, integer, real, integer, real, real, real, integer, integer, integer, real, real\n)",
            ),
        )

        // Scrubs meals_json when share_meals or share_results_enabled is revoked
        assertTrue(lower.contains("when v_profile.share_results_enabled and v_profile.share_meals"))
        assertTrue(lower.contains("else '[]'::jsonb"))

        // Security invariants
        assertFalse("Must never use deprecated auth.role()", lower.contains("auth.role()"))
        assertFalse("Must never grant privileges to anon", Regex("\\bto\\s+anon\\b").containsMatchIn(lower))
        assertFalse(
            "Policies must not inspect raw user_metadata",
            Regex("create\\s+policy[\\s\\S]*?user_metadata").containsMatchIn(lower),
        )

        val fnRegex = Regex("create\\s+or\\s+replace\\s+function\\s+([a-z0-9_.]+)[\\s\\S]*?\\\$\\$[\\s\\S]*?\\\$\\$;")
        val matches = fnRegex.findAll(lower).toList()
        assertEquals(3, matches.size)

        matches.forEach { match ->
            val fnName = match.groupValues[1]
            val fnSql = match.value
            assertTrue("Function $fnName must set search_path = ''", fnSql.contains("set search_path = ''"))
            if (fnName.startsWith("public.")) {
                assertTrue("Function $fnName must use security definer", fnSql.contains("security definer"))
                assertTrue("Public RPC $fnName must enforce auth.uid() check", fnSql.contains("auth.uid()"))
                assertTrue("Public RPC $fnName must revoke from public, anon", lower.contains("revoke all on function $fnName("))
                assertTrue("Public RPC $fnName must grant execute to authenticated", lower.contains("grant execute on function $fnName("))
            }
        }

        val dollarPairs = Regex("\\\$\\$").findAll(sql).count()
        assertEquals("Unbalanced $$ blocks in SQL migration", 0, dollarPairs % 2)
    }
}
