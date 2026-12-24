package family.heartwatch

import android.content.Context
import java.text.DateFormat
import java.util.Date

/** Everything stays on the watch. */
class Store(c: Context) {
    private val p = c.getSharedPreferences("heart", Context.MODE_PRIVATE)
    var on: Boolean
        get() = p.getBoolean("on", false)
        set(v) = p.edit().putBoolean("on", v).apply()
    var status: String
        get() = p.getString("status", "Off")!!
        set(v) = p.edit().putString("status", v).apply()
    val log: String get() = p.getString("log", "")!!

    fun addLog(line: String, now: Long) {
        val stamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(now))
        p.edit().putString("log", (listOf("$stamp  $line") + log.lines()).filter { it.isNotBlank() }
            .take(20).joinToString("\n")).apply()
    }
}
