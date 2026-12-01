package com.example.smartclock.ui

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/** 알람이 제때 울리는 데 필요한 권한 상태와 설정 화면 이동 */
object Permissions {
    fun notifications(c: Context) = NotificationManagerCompat.from(c).areNotificationsEnabled()

    fun exactAlarm(c: Context) =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun fullScreen(c: Context) =
        Build.VERSION.SDK_INT < 34 || c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun batteryUnrestricted(c: Context) =
        c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    fun essentialOk(c: Context) = notifications(c) && exactAlarm(c) && fullScreen(c) && batteryUnrestricted(c)

    val isXiaomi: Boolean
        get() = Build.MANUFACTURER.equals("Xiaomi", true) || Build.BRAND.lowercase() in setOf("xiaomi", "redmi", "poco")

    private fun pkgUri(c: Context) = Uri.parse("package:${c.packageName}")

    fun openNotificationSettings(c: Context) = launch(
        c,
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName),
    )

    fun openExactAlarmSettings(c: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) launch(c, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri(c)))
    }

    fun openFullScreenSettings(c: Context) {
        if (Build.VERSION.SDK_INT >= 34) launch(c, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkgUri(c)))
    }

    @android.annotation.SuppressLint("BatteryLife")
    fun openBatterySettings(c: Context) =
        launch(c, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri(c)))

    /** 샤오미 보안 앱의 "자동 시작" 화면 */
    fun openXiaomiAutostart(c: Context) = launch(
        c,
        Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
    )

    /** 샤오미 "기타 권한" (잠금 화면에 표시, 백그라운드에서 팝업 창 표시) */
    fun openXiaomiOtherPermissions(c: Context) = launch(
        c,
        Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            .putExtra("extra_pkgname", c.packageName),
    )

    fun openAppDetails(c: Context) = launch(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri(c)), fallback = false)

    private fun launch(c: Context, intent: Intent, fallback: Boolean = true) {
        try {
            c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            if (fallback) openAppDetails(c)
        } catch (e: SecurityException) {
            if (fallback) openAppDetails(c)
        }
    }
}
