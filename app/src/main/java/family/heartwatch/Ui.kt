package family.heartwatch

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.widget.Button

object Ui {
    fun dp(c: Context, v: Float) = (v * c.resources.displayMetrics.density).toInt()

    fun pill(c: Context, value: String, light: Int, deep: Int, action: () -> Unit) = Button(c).apply {
        text = value; textSize = 17f; isAllCaps = false; setTextColor(Color.WHITE); maxLines = 1
        gravity = Gravity.CENTER; setPadding(0, 0, 0, 0); minHeight = 0; minimumHeight = 0; stateListAnimator = null
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        background = RippleDrawable(ColorStateList.valueOf(0x55FFFFFF),
            GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(light, deep)).apply { cornerRadius = dp(c, 28f).toFloat() }, null)
        setOnClickListener { action() }
    }
}
