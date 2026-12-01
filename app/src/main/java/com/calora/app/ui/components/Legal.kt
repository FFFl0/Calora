package com.calora.app.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.calora.app.ui.icons.CaloraIcons
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Corners

/** The privacy policy and the consent text bundled in assets/legal. */
enum class LegalDoc(val asset: String, val title: String) {
    PRIVACY("legal/privacy.md", "Политика конфиденциальности"),
    CONSENT("legal/consent.md", "Согласие на обработку данных"),
}

/** Consent bookkeeping on the device; bump [VERSION] when the texts change materially. */
object LegalConsent {
    const val VERSION = 1
    private fun prefs(c: Context) = c.getSharedPreferences("calora_legal", Context.MODE_PRIVATE)
    fun accepted(c: Context, userId: String) = prefs(c).getInt("v.$userId", 0) >= VERSION
    fun accept(c: Context, userId: String) = prefs(c).edit().putInt("v.$userId", VERSION).putLong("at.$userId", System.currentTimeMillis()).apply()
    /** Set during sign-up, before the user id exists. */
    fun acceptPending(c: Context) = prefs(c).edit().putBoolean("pending", true).apply()
    fun consumePending(c: Context, userId: String): Boolean {
        val p = prefs(c)
        if (!p.getBoolean("pending", false)) return false
        p.edit().remove("pending").apply(); accept(c, userId); return true
    }
}

/** Renders the small Markdown subset used by the legal texts: headings, bullets, **bold**. */
@Composable
fun LegalText(doc: LegalDoc, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val c = Calora.colors
    val lines = remember(doc) { runCatching { context.assets.open(doc.asset).bufferedReader().readLines() }.getOrDefault(emptyList()) }
    Column(modifier) {
        lines.forEach { raw ->
            val line = raw.trimEnd()
            when {
                line.isBlank() -> Spacer(Modifier.height(6.dp))
                line.startsWith("# ") -> Text(line.removePrefix("# "), style = Calora.type.title, color = c.ink, modifier = Modifier.padding(bottom = 4.dp))
                line.startsWith("## ") -> Text(line.removePrefix("## "), style = Calora.type.bodyStrong, color = c.ink, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                line.startsWith("- ") -> Row(Modifier.padding(vertical = 2.dp)) {
                    Text("—", style = Calora.type.small, color = c.inkMute, modifier = Modifier.width(18.dp))
                    Text(bold(line.removePrefix("- ")), style = Calora.type.small, color = c.inkSoft)
                }
                else -> Text(bold(line), style = Calora.type.small, color = c.inkSoft)
            }
        }
    }
}

private fun bold(s: String) = buildAnnotatedString {
    s.split("**").forEachIndexed { i, part -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(part) } else append(part) }
}

@Composable
fun LegalSheet(doc: LegalDoc, onDismiss: () -> Unit) {
    CaloraSheet(onDismiss) {
        LegalText(doc, Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()))
        Spacer(Modifier.height(12.dp))
        CaloraButton("Закрыть", onDismiss, Modifier.fillMaxWidth(), tone = ButtonTone.Outline)
    }
}

/** A checkbox row whose label can open a document. */
@Composable
fun ConsentCheck(checked: Boolean, onChange: (Boolean) -> Unit, text: String, link: String, onLink: () -> Unit, error: Boolean = false) {
    val c = Calora.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.padding(top = 2.dp).size(22.dp).border(1.5.dp, if (checked) c.ink else if (error) c.tomato else c.inkMute, Corners.control)
                .background(if (checked) c.ink else Color.Transparent, Corners.control).clickable { onChange(!checked) },
            contentAlignment = Alignment.Center,
        ) { if (checked) Icon(CaloraIcons.Check, null, tint = c.paper, modifier = Modifier.size(16.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).clickable { onChange(!checked) }) {
            Text(text, style = Calora.type.small, color = if (error && !checked) c.tomato else c.ink)
            Text(link, style = Calora.type.labelStrong, color = c.tomato, modifier = Modifier.padding(top = 2.dp).clickable(onClick = onLink))
        }
    }
}
