package dev.febry.tray

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * ACCESS_LOCAL_NETWORK was introduced with Android 17 (API 37). Android 16 and
 * older keep the normal INTERNET permission model; asking for the permission
 * there always resolves as denied because the platform does not know it.
 */
object LocalNetworkPermission {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    const val REQUIRED_FROM_SDK = 37

    fun isRequired(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= REQUIRED_FROM_SDK

    fun isGranted(context: Context): Boolean {
        if (!isRequired()) return true
        return context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED
    }
}
