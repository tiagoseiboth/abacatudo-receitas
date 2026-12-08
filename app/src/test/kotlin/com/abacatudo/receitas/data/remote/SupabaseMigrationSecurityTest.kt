package com.abacatudo.receitas.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SupabaseMigrationSecurityTest {

    private fun resolveMigrationFile(): File {
        val relative = "supabase/migrations/20261208200000_friends_and_groups.sql"
        val candidates = listOf(
            File(relative),
            File("../$relative"),
        )
        return candidates.firstOrNull { it.exists() } ?: error("Migration SQL not found: $relative")
    }

    @Test
    fun `migration defines all required tables with RLS enabled and zero deprecated auth patterns`() {
        val sql = resolveMigrationFile().readText(Charsets.UTF_8)
        val lower = sql.lowercase()

        val requiredTables = listOf(
            "social_profiles",
            "blocked_users",
            "friendships",
            "friendship_requests",
            "user_invites",
            "groups",
            "group_members",
            "group_invites",
            "shared_results",
            "notifications",
        )

        requiredTables.forEach { table ->
            assertTrue("Missing CREATE TABLE public.$table", lower.contains("create table if not exists public.$table"))
            assertTrue(
                "Missing ENABLE ROW LEVEL SECURITY for public.$table",
                lower.contains("alter table public.$table enable row level security"),
            )
        }

        assertFalse("Must never use deprecated auth.role()", lower.contains("auth.role()"))
        assertFalse("Must never grant privileges to anon", Regex("\\bto\\s+anon\\b").containsMatchIn(lower))
        assertFalse(
            "Policies must not inspect raw user_metadata",
            Regex("create\\s+policy[\\s\\S]*?user_metadata").containsMatchIn(lower),
        )
    }

    @Test
    fun `all security definer functions set search_path empty and update policies have with check`() {
        val sql = resolveMigrationFile().readText(Charsets.UTF_8)
        val lower = sql.lowercase()

        val fnRegex = Regex("create\\s+or\\s+replace\\s+function\\s+([a-z0-9_.]+)[\\s\\S]*?\\\$\\$[\\s\\S]*?\\\$\\$;")
        val matches = fnRegex.findAll(lower).toList()
        assertTrue("Expected SQL functions in migration", matches.size >= 20)

        matches.forEach { match ->
            val fnName = match.groupValues[1]
            val fnSql = match.value
            if (fnSql.contains("security definer")) {
                assertTrue("Function $fnName must set search_path = ''", fnSql.contains("set search_path = ''"))
            }
            if (fnName.startsWith("public.")) {
                assertTrue(
                    "Public RPC $fnName must enforce auth.uid() check",
                    fnSql.contains("auth.uid()"),
                )
                assertTrue(
                    "Public RPC $fnName must revoke from public, anon",
                    lower.contains("revoke all on function $fnName("),
                )
            }
        }

        val updatePolicyRegex = Regex("create\\s+policy\\s+([a-z0-9_]+)\\s+on\\s+[a-z0-9_.]+\\s+for\\s+update[\\s\\S]*?;")
        val updatePolicies = updatePolicyRegex.findAll(lower).toList()
        assertTrue("Expected UPDATE policies", updatePolicies.isNotEmpty())
        updatePolicies.forEach { policy ->
            assertTrue("UPDATE policy ${policy.groupValues[1]} must include USING", policy.value.contains("using ("))
            assertTrue("UPDATE policy ${policy.groupValues[1]} must include WITH CHECK", policy.value.contains("with check ("))
        }

        // Storage avatars policies must cover SELECT, INSERT and UPDATE
        assertTrue(lower.contains("on storage.objects for select"))
        assertTrue(lower.contains("on storage.objects for insert"))
        assertTrue(lower.contains("on storage.objects for update"))

        // Verify balanced $$ delimiters
        val dollarPairs = Regex("\\\$\\$").findAll(sql).count()
        assertEquals("Unbalanced $$ blocks in SQL migration", 0, dollarPairs % 2)
    }
}
