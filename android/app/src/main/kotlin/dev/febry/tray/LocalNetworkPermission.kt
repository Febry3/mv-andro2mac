package dev.febry.tray

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * ACCESS_LOCAL_NETWORK was introduced with Android 16 (API 36) and is enforced for
 * apps targeting 36+. Older versions keep the normal INTERNET permission model.
 */
object LocalNetworkPermission {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    const val REQUIRED_FROM_SDK = 36

    fun isRequired(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= REQUIRED_FROM_SDK

    fun isGranted(context: Context): Boolean {
        if (!isRequired()) return true
        return context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED
    }
}
