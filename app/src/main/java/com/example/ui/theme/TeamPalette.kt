package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.model.TeamSide

data class TeamVisualStyle(
    val color: Color,
    val darkColor: Color,
    val softColor: Color,
    val defaultName: String,
    val shortName: String
)

object TeamPalette {
    val RED = TeamVisualStyle(
        color = TeamRed,
        darkColor = TeamRedDark,
        softColor = TeamRedSoft,
        defaultName = "الفريق الأحمر",
        shortName = "الأحمر"
    )
    val BLUE = TeamVisualStyle(
        color = TeamBlue,
        darkColor = TeamBlueDark,
        softColor = TeamBlueSoft,
        defaultName = "الفريق الأزرق",
        shortName = "الأزرق"
    )
    val GREEN = TeamVisualStyle(
        color = Color(0xFF10B981),
        darkColor = Color(0xFF0A2E22),
        softColor = Color(0x3D10B981),
        defaultName = "الفريق الأخضر",
        shortName = "الأخضر"
    )
    val YELLOW = TeamVisualStyle(
        color = Color(0xFFFBBF24),
        darkColor = Color(0xFF332607),
        softColor = Color(0x3DFBBF24),
        defaultName = "الفريق الأصفر",
        shortName = "الأصفر"
    )
    val PURPLE = TeamVisualStyle(
        color = Color(0xFFA855F7),
        darkColor = Color(0xFF24113B),
        softColor = Color(0x3DA855F7),
        defaultName = "الفريق البنفسجي",
        shortName = "البنفسجي"
    )
    val ORANGE = TeamVisualStyle(
        color = Color(0xFFF97316),
        darkColor = Color(0xFF361807),
        softColor = Color(0x3DF97316),
        defaultName = "الفريق البرتقالي",
        shortName = "البرتقالي"
    )

    fun styleFor(team: TeamSide): TeamVisualStyle = when (team) {
        TeamSide.RED -> RED
        TeamSide.BLUE -> BLUE
        TeamSide.GREEN -> GREEN
        TeamSide.YELLOW -> YELLOW
        TeamSide.PURPLE -> PURPLE
        TeamSide.ORANGE -> ORANGE
    }

    fun colorFor(team: TeamSide): Color = styleFor(team).color

    fun darkColorFor(team: TeamSide): Color = styleFor(team).darkColor

    fun softColorFor(team: TeamSide): Color = styleFor(team).softColor

    fun defaultNameFor(team: TeamSide): String = styleFor(team).defaultName
}
