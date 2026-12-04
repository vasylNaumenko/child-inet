package app.childinet

import java.text.DateFormat
import java.util.Date

/** Clock time in the user's locale, e.g. 16:40 or 4:40 PM. */
fun formatTime(at: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))

/** Countdown as m:ss or h:mm:ss, rounded up to whole seconds. */
fun formatLeft(ms: Long): String {
    val total = (ms.coerceAtLeast(0) + 999) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
