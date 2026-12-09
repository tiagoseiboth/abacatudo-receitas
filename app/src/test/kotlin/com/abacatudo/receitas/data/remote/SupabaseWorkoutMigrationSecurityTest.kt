package com.abacatudo.receitas.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SupabaseWorkoutMigrationSecurityTest {

    private fun resolveMigrationFile(): File {
        val relative = "supabase/migrations/20261209120000_gym_agenda_checkins.sql"
        val candidates = listOf(
            File(relative),
            File("../$relative"),
        )
        return candidates.firstOrNull { it.exists() } ?: error("Migration SQL not found: $relative")
    }

    @Test
    fun `workout migration enables RLS on all new tables, adds storage bucket and extends notifications`() {
        val sql = resolveMigrationFile().readText(Charsets.UTF_8)
        val lower = sql.lowercase()

        val requiredTables = listOf(
            "workout_schedules",
            "workout_schedule_overrides",
            "workout_checkins",
            "workout_checkin_groups",
            "group_challenges",
            "workout_meetups",
            "workout_meetup_rsvps",
            "workout_nudges",
        )

        requiredTables.forEach { table ->
            assertTrue("Missing CREATE TABLE public.$table", lower.contains("create table if not exists public.$table"))
            assertTrue(
                "Missing ENABLE ROW LEVEL SECURITY for public.$table",
                lower.contains("alter table public.$table enable row level security"),
            )
            assertTrue(
                "Missing REVOKE FROM public, anon on public.$table",
                lower.contains("revoke all on public.$table from public, anon"),
            )
        }

        val newNotificationTypes = listOf(
            "'workout_checkin'",
            "'workout_nudge'",
            "'meetup_invite'",
            "'meetup_response'",
            "'challenge_created'",
        )
        newNotificationTypes.forEach { nt ->
            assertTrue("Missing notification type $nt", lower.contains(nt))
        }

        assertTrue(lower.contains("unique (sender_id, target_user_id, group_id, nudge_date)"))
        assertTrue(lower.contains("unlink_departed_member_checkins"))
        assertTrue(lower.contains("'checkin-photos'"))
        assertTrue(lower.contains("358400"))
        assertFalse("Must never use deprecated auth.role()", lower.contains("auth.role()"))
        assertFalse("Must never grant privileges to anon", Regex("\\bto\\s+anon\\b").containsMatchIn(lower))
        assertFalse(
            "Policies must not inspect raw user_metadata",
            Regex("create\\s+policy[\\s\\S]*?user_metadata").containsMatchIn(lower),
        )
    }

    @Test
    fun `workout RPCs enforce auth uid, search_path empty and UPDATE policies have with check`() {
        val sql = resolveMigrationFile().readText(Charsets.UTF_8)
        val lower = sql.lowercase()

        val fnRegex = Regex("create\\s+or\\s+replace\\s+function\\s+([a-z0-9_.]+)[\\s\\S]*?\\\$\\$[\\s\\S]*?\\\$\\$;")
        val matches = fnRegex.findAll(lower).toList()
        assertTrue("Expected at least 15 workout SQL functions", matches.size >= 15)

        matches.forEach { match ->
            val fnName = match.groupValues[1]
            val fnSql = match.value
            if (fnSql.contains("security definer")) {
                assertTrue("Function $fnName must set search_path = ''", fnSql.contains("set search_path = ''"))
            }
            if (fnName.startsWith("public.")) {
                assertTrue("Public RPC $fnName must enforce auth.uid()", fnSql.contains("auth.uid()"))
                assertTrue(
                    "Public RPC $fnName must revoke from public, anon",
                    lower.contains("revoke all on function $fnName("),
                )
                assertTrue(
                    "Public RPC $fnName must grant execute to authenticated",
                    lower.contains("grant execute on function $fnName("),
                )
            }
        }

        val updatePolicies = Regex("create\\s+policy\\s+([a-z0-9_]+)\\s+on\\s+[a-z0-9_.]+\\s+for\\s+update[\\s\\S]*?;")
            .findAll(lower)
            .toList()
        assertTrue("Expected storage UPDATE policy", updatePolicies.isNotEmpty())
        updatePolicies.forEach { policy ->
            assertTrue("UPDATE policy ${policy.groupValues[1]} must include USING", policy.value.contains("using ("))
            assertTrue("UPDATE policy ${policy.groupValues[1]} must include WITH CHECK", policy.value.contains("with check ("))
        }

        val dollarPairs = Regex("\\\$\\$").findAll(sql).count()
        assertEquals("Unbalanced $$ blocks in SQL migration", 0, dollarPairs % 2)
    }
}
