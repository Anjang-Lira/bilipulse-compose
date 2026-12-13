package com.lira.bilipulse.cmp3

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge

/**
 * 统一开启边到边显示：状态栏与导航栏都画在内容底下（透明），
 * 只有图标（时间/电量/手势条）的明暗跟着 App 的深色开关走。
 */
internal fun ComponentActivity.edgeToEdgeBars(dark: Boolean) {
    // 透明系统栏之上系统还会自己垫一层“对比度蒙层”（状态栏发黑、导航栏发白），关掉
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
    }
    val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
}
