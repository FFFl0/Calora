package com.calora.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Calora palette. Six colours, each with one job:
 *  milk    – the page. Everything sits on warm paper, not on white.
 *  ink     – text and structure (rules, axes, primary actions).
 *  olive   – "on track": progress, positive deltas, confirmations.
 *  tomato  – attention: the one thing to look at, overages, the add action.
 *  sand    – quiet surfaces: tracks, inputs, selected states.
 *  card    – white, reserved for content that is lifted off the page (sheets, photo plates).
 */
object CaloraPalette {
    val Milk = Color(0xFFF6F4ED)
    val Ink = Color(0xFF252720)
    val Olive = Color(0xFF78836A)
    val Tomato = Color(0xFFD8795B)
    val Sand = Color(0xFFE6E0D3)
    val Card = Color(0xFFFFFFFF)

    // Derived tints — only ever alpha or a mix of the six above.
    val InkSoft = Color(0xFF5C5E55)      // secondary text (ink @ ~75% on milk)
    val InkMute = Color(0xFF8E8F86)      // captions, axis labels
    val Rule = Color(0xFFD9D4C7)         // hairlines
    val SandDeep = Color(0xFFD6CEBD)     // pressed sand
    val OliveTint = Color(0xFFE3E6DA)
    val TomatoTint = Color(0xFFF4E0D6)

    // Dark counterpart: "night edition" of the same paper.
    val NightPaper = Color(0xFF1B1C18)
    val NightCard = Color(0xFF24261F)
    val NightInk = Color(0xFFECE9DF)
    val NightSand = Color(0xFF34362E)
    val NightRule = Color(0xFF3A3C34)
}

@Immutable
data class CaloraColors(
    val paper: Color,
    val card: Color,
    val ink: Color,
    val inkSoft: Color,
    val inkMute: Color,
    val rule: Color,
    val sand: Color,
    val sandDeep: Color,
    val olive: Color,
    val oliveTint: Color,
    val tomato: Color,
    val tomatoTint: Color,
    val onAccent: Color,
    val isDark: Boolean,
)

val LightCaloraColors = CaloraColors(
    paper = CaloraPalette.Milk,
    card = CaloraPalette.Card,
    ink = CaloraPalette.Ink,
    inkSoft = CaloraPalette.InkSoft,
    inkMute = CaloraPalette.InkMute,
    rule = CaloraPalette.Rule,
    sand = CaloraPalette.Sand,
    sandDeep = CaloraPalette.SandDeep,
    olive = CaloraPalette.Olive,
    oliveTint = CaloraPalette.OliveTint,
    tomato = CaloraPalette.Tomato,
    tomatoTint = CaloraPalette.TomatoTint,
    onAccent = CaloraPalette.Milk,
    isDark = false,
)

val DarkCaloraColors = CaloraColors(
    paper = CaloraPalette.NightPaper,
    card = CaloraPalette.NightCard,
    ink = CaloraPalette.NightInk,
    inkSoft = Color(0xFFB9B7AD),
    inkMute = Color(0xFF8A8A80),
    rule = CaloraPalette.NightRule,
    sand = CaloraPalette.NightSand,
    sandDeep = Color(0xFF41443A),
    olive = Color(0xFF9AA68A),
    oliveTint = Color(0xFF2E3328),
    tomato = Color(0xFFE08A6D),
    tomatoTint = Color(0xFF3D2A22),
    onAccent = CaloraPalette.NightPaper,
    isDark = true,
)

val LocalCaloraColors = staticCompositionLocalOf { LightCaloraColors }
