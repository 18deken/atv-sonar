package mx.atvsonar.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class SonarApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    ONLINE_DOWNLOAD_CHANNEL,
                    "Descargas online",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { description = "Progreso de descargas iniciadas desde SONAR" },
            )
        }
    }

    companion object {
        const val ONLINE_DOWNLOAD_CHANNEL = "atv_online_downloads"
    }
}
