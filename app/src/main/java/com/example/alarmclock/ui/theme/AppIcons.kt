package com.example.alarmclock.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * 只用到的那几个图标，手写成 vector。
 *
 * material-icons-core 里没有闹钟/沙漏/暂停/重播/停止，而 icons-extended 会把上千个图标
 * 一起打进包里（debug 直接多出好几 MB）。这里 5 个图标二十来行就够，包体也干净。
 */
object AppIcons {

    val Alarm: ImageVector = build(
        "Alarm",
        "M22,5.72l-4.6,-3.86 -0.65,0.76 4.6,3.86 0.65,-0.76zM7.88,3.39L6.6,1.92 2,5.71l1.29,1.47 " +
            "4.59,-3.79zM12,4c-4.97,0 -9,4.03 -9,9s4.02,9 9,9 9,-4.03 9,-9 -4.03,-9 -9,-9zM12,20" +
            "c-3.87,0 -7,-3.13 -7,-7s3.13,-7 7,-7 7,3.13 7,7 -3.13,7 -7,7zM12.5,8L11,8v6l4.75,2.85 " +
            "0.75,-1.23 -4,-2.37z"
    )

    val Hourglass: ImageVector = build(
        "Hourglass",
        "M6,2v6h0.01L6,8.01 10,12l-4,4 0.01,0.01H6V22h12v-5.99h-0.01L18,16l-4,-4 " +
            "4,-3.99 -0.01,-0.01H18V2H6zM16,16.5V20H8v-3.5l4,-4 4,4zM12,11.5l-4,-4V4h8v3.5l-4,4z"
    )

    val Pause: ImageVector = build("Pause", "M6,19h4V5H6v14zM14,5v14h4V5h-4z")

    val Stop: ImageVector = build("Stop", "M6,6h12v12H6z")

    val Replay: ImageVector = build(
        "Replay",
        "M12,5V1L7,6l5,5V7c3.31,0 6,2.69 6,6s-2.69,6 -6,6 -6,-2.69 -6,-6H4c0,4.42 3.58,8 8,8" +
            "s8,-3.58 8,-8 -3.58,-8 -8,-8z"
    )

    private fun build(name: String, pathData: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            addPath(
                pathData = addPathNodes(pathData),
                fill = SolidColor(Color.Black)
            )
        }.build()
}
