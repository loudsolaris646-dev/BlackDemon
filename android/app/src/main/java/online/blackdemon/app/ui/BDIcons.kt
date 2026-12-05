package online.blackdemon.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Фирменные тонкие иконки BlackDemon 2.0: одна толщина линии (1.7), скруглённые концы,
 * острые «демонические» детали (рога у профиля, гребень у щита, зубцы короны).
 */
object BDIcons {
    private fun icon(name: String, vararg paths: String, width: Float = 1.7f): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach { d ->
            b.addPath(
                pathData = addPathNodes(d), fill = null, stroke = SolidColor(Color.White), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    /** Дом с острой крышей. */
    val Home = icon("bd_home", "M3.5 11 L12 3.5 L20.5 11", "M5.5 9.5 V20 H10 V14.5 H14 V20 H18.5 V9.5")

    /** Щит с гребнем. */
    val Shield = icon("bd_shield", "M12 2.8 L19.5 5.8 V11.5 C19.5 16 16.3 19.4 12 21.2 C7.7 19.4 4.5 16 4.5 11.5 V5.8 Z", "M12 7 V12.5")

    /** Щит с галочкой — защищено. */
    val ShieldOk = icon("bd_shield_ok", "M12 2.8 L19.5 5.8 V11.5 C19.5 16 16.3 19.4 12 21.2 C7.7 19.4 4.5 16 4.5 11.5 V5.8 Z", "M8.5 12 L11 14.5 L15.8 9.5")

    /** Корона с тремя зубцами. */
    val Crown = icon("bd_crown", "M3.5 8 L7.5 12 L12 5 L16.5 12 L20.5 8 L18.8 18 H5.2 Z", "M6 20.5 H18")

    /** Профиль демона: голова с рогами. */
    val Demon = icon("bd_demon", "M8 7.5 C6.5 6 6 4.2 6.3 2.8 C7.4 4.4 8.6 5.2 9.8 5.6", "M16 7.5 C17.5 6 18 4.2 17.7 2.8 C16.6 4.4 15.4 5.2 14.2 5.6",
        "M12 5.2 A4.3 4.3 0 1 1 11.99 5.2 Z", "M4.5 21 C5.3 16.8 8.3 14.6 12 14.6 C15.7 14.6 18.7 16.8 19.5 21")

    /** Шестерёнка (6 зубцов, острая). */
    val Gear = icon("bd_gear",
        "M12 2.5 L13.6 5 L16.6 4.3 L17.2 7.3 L20 8.4 L18.8 11.2 L20.6 13.6 L18 15.2 L18.1 18.3 L15 18.3 L13.4 21 L11 19.2 L8.4 20.7 L7.4 17.8 L4.4 17.2 L5 14.2 L3 12 L5.2 9.9 L4.6 6.9 L7.6 6.4 L8.8 3.6 L11.2 4.8 Z",
        "M12 9 A3 3 0 1 1 11.99 9 Z")

    /** Колокольчик. */
    val Bell = icon("bd_bell", "M6 16.5 V11 C6 7.3 8.6 4.8 12 4.8 C15.4 4.8 18 7.3 18 11 V16.5 L19.5 18 H4.5 Z", "M10 20.5 C10.5 21.3 11.2 21.6 12 21.6 C12.8 21.6 13.5 21.3 14 20.5", "M12 2.4 V4.8")

    /** Молния. */
    val Bolt = icon("bd_bolt", "M13.5 2.5 L5.5 13.5 H11.5 L10.5 21.5 L18.5 10.5 H12.5 Z")

    /** Трафик: столбики графика. */
    val Chart = icon("bd_chart", "M4 20.5 H20", "M6.5 17 V12", "M10 17 V7", "M13.5 17 V10", "M17 17 V4.5")

    /** Ракета (белые списки). */
    val Rocket = icon("bd_rocket", "M14.5 4 C18 3 20.5 3 21 3.5 C21.5 4 21.5 6.5 20.5 10 L13 17.5 L7 11.5 Z",
        "M7 11.5 L4 11 L7 7.5 H11", "M13 17.5 L13.5 20.5 L17 17.5 V13.5", "M7.5 16.5 L4 20", "M16 8.5 A1.2 1.2 0 1 1 15.99 8.5 Z")

    /** Питание. */
    val Power = icon("bd_power", "M12 3.5 V11.5", "M7.2 6.4 A7.5 7.5 0 1 0 16.8 6.4", width = 2.2f)

    /** Глобус. */
    val Globe = icon("bd_globe", "M12 3 A9 9 0 1 1 11.99 3 Z", "M3 12 H21", "M12 3 C9.3 5.6 9.3 18.4 12 21", "M12 3 C14.7 5.6 14.7 18.4 12 21")

    val Down = icon("bd_down", "M12 4 V19", "M6 13.5 L12 19.5 L18 13.5")
    val Up = icon("bd_up", "M12 20 V5", "M6 10.5 L12 4.5 L18 10.5")
    val Timer = icon("bd_timer", "M12 6.5 A7.3 7.3 0 1 1 11.99 6.5 Z", "M12 10 V14 L14.5 15.5", "M9.5 2.8 H14.5", "M18.2 6.2 L19.8 4.6")
    val Chevron = icon("bd_chev", "M9.5 5.5 L16 12 L9.5 18.5")
    val Arrow = icon("bd_arrow", "M4.5 12 H19", "M13.5 6.5 L19 12 L13.5 17.5")
    val ChevronDown = icon("bd_chev_down", "M6 9.5 L12 15.5 L18 9.5")
}
