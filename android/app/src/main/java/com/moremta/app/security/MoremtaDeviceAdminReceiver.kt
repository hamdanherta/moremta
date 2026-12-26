package com.moremta.app.security

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context

class MoremtaDeviceAdminReceiver : DeviceAdminReceiver() {
    companion object {
        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, MoremtaDeviceAdminReceiver::class.java)
    }
}
