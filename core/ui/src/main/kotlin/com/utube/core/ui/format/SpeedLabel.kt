package com.utube.core.ui.format

import kotlin.math.roundToInt

/** "1×", "1.25×", "0.5×". */
fun speedLabel(speed: Float): String {
    val hundredths = (speed * 100).roundToInt()
    val text = when {
        hundredths % 100 == 0 -> (hundredths / 100).toString()
        hundredths % 10 == 0 -> "%d.%d".format(hundredths / 100, hundredths % 100 / 10)
        else -> "%d.%02d".format(hundredths / 100, hundredths % 100)
    }
    return "$text×"
}
