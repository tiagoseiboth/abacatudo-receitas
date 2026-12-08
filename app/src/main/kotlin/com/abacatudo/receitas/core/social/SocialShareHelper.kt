package com.abacatudo.receitas.core.social

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Utilitários Android para copiar códigos de convite, compartilhar texto e abrir cliente de e-mail. */
object SocialShareHelper {

    private const val RELEASES_URL = "https://github.com/tiagoseiboth/abacatudo-receitas/releases"

    fun copyToClipboard(context: Context, label: String, text: String): Boolean = runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        true
    }.getOrDefault(false)

    fun shareFriendInviteCode(context: Context, displayName: String, inviteCode: String) {
        val message = buildString {
            appendLine("Vamos acompanhar nossas metas no Abacatudo Receitas!")
            appendLine("Meu código de amigo: $inviteCode")
            if (displayName.isNotBlank()) {
                appendLine("Nome: $displayName")
            }
            appendLine()
            append("Baixe o app: $RELEASES_URL")
        }
        launchShareSheet(context, subject = "Convite Abacatudo Receitas", text = message)
    }

    fun shareGroupInviteCode(context: Context, groupName: String, inviteCode: String) {
        val message = buildString {
            appendLine("Entre no grupo privado \"$groupName\" no Abacatudo Receitas!")
            appendLine("Código do grupo: $inviteCode")
            appendLine()
            append("Baixe o app: $RELEASES_URL")
        }
        launchShareSheet(context, subject = "Grupo no Abacatudo Receitas", text = message)
    }

    fun openEmailSignupInvite(
        context: Context,
        targetEmail: String,
        inviterName: String,
        personalCode: String,
        inviteToken: String?,
    ) {
        val subject = "Convite para o Abacatudo Receitas"
        val body = buildString {
            appendLine("Olá!")
            appendLine()
            appendLine("${inviterName.ifBlank { "Um amigo" }} convidou você para acompanhar hábitos alimentares, hidratação e metas no aplicativo Abacatudo Receitas.")
            appendLine()
            appendLine("1. Baixe e instale a versão mais recente: $RELEASES_URL")
            appendLine("2. Crie sua conta na aba Amigos usando este e-mail ($targetEmail).")
            if (personalCode.isNotBlank()) {
                appendLine("3. Seu convite será vinculado automaticamente (código alternativo: $personalCode).")
            }
            if (!inviteToken.isNullOrBlank()) {
                appendLine("Código de referência do convite: $inviteToken")
            }
        }

        val cleanEmail = targetEmail.trim()
        val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:")
            putExtra(Intent.EXTRA_EMAIL, arrayOf(cleanEmail))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val launched = runCatching {
            context.startActivity(Intent.createChooser(emailIntent, "Enviar convite por e-mail"))
            true
        }.getOrDefault(false)

        if (!launched) {
            launchShareSheet(context, subject = subject, text = body)
        }
    }

    private fun launchShareSheet(context: Context, subject: String, text: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(Intent.createChooser(sendIntent, subject))
        }
    }
}
