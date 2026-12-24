package family.heartwatch

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

object Permissions {
    /** Asked for first: read her heart rate and show alerts. */
    val basic: Array<String> get() = buildList {
        add(if (Build.VERSION.SDK_INT >= 36) "android.permission.health.READ_HEART_RATE" else Manifest.permission.BODY_SENSORS)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    /** Asked for second, on its own as Android requires: keep working without the app being opened. */
    val background: Array<String> get() = when {
        Build.VERSION.SDK_INT >= 36 -> arrayOf("android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND")
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.BODY_SENSORS_BACKGROUND)
        else -> emptyArray()
    }

    /** For the 30-second ECG check. */
    val ecg: Array<String> get() = arrayOf(if (Build.VERSION.SDK_INT >= 36)
        "com.samsung.android.hardware.sensormanager.permission.READ_ADDITIONAL_HEALTH_DATA" else Manifest.permission.BODY_SENSORS)

    fun has(c: Context, wanted: Array<String>) =
        wanted.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
}
