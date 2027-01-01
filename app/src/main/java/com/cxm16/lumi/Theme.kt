package com.cxm16.lumi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

data class Palette(val background: Color, val surface: Color, val text: Color, val muted: Color, val dark: Boolean)

val LightPalette = Palette(Color(0xFFF1F4F9), Color.White, Color(0xFF1B1E2B), Color(0xFF6B7185), false)
val DarkPalette = Palette(Color(0xFF12141C), Color(0xFF1E212D), Color(0xFFEDEFF7), Color(0xFF9BA1B5), true)
val BlackPalette = Palette(Color.Black, Color(0xFF131419), Color(0xFFEDEFF7), Color(0xFF9BA1B5), true)

var palette by mutableStateOf(LightPalette)

/** True when the user asked for less motion. */
var calm by mutableStateOf(false)

val Ink: Color get() = palette.text
val Mist: Color get() = palette.background
val Panel: Color get() = palette.surface
val Soft: Color get() = palette.muted
val Accent = Color(0xFF6474E5)
val Mint = Color(0xFF4DB6AC)
