package com.twoxsports.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val permission = if (granted) "granted" else "denied"
            webView.evaluateJavascript(
                "window.__syncNotificationPermission && window.__syncNotificationPermission('$permission');",
                null
            )
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        createNotificationChannel()

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            settings.allowFileAccess = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    installNotificationBridge()
                }
            }
            addJavascriptInterface(NotificationBridge(), "AndroidNotification")
            setOnLongClickListener { true }
        }

        setContentView(webView)
        webView.loadUrl("file:///android_asset/index.html")
    }

    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notification_channel_description)
                enableVibration(true)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun notificationsEnabled(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(this).areNotificationsEnabled()
    }

    private fun installNotificationBridge() {
        val permission = if (notificationsEnabled()) "granted" else "default"
        val script = """
            (function () {
              var Bridge = window.AndroidNotification;
              window.__syncNotificationPermission = function (value) {
                if (window.Notification) window.Notification.permission = value;
              };
                function AndroidNotification(title, options) {
                  this.title = title;
                  this.body = options && options.body ? options.body : "";
                  if (Bridge.isPermissionGranted()) {
                    Bridge.showNotification(title, this.body);
                  }
                }
                AndroidNotification.permission = '$permission';
                AndroidNotification.requestPermission = function () {
                  Bridge.requestPermission();
                  return Promise.resolve(
                    Bridge.isPermissionGranted() ? 'granted' : 'default'
                  );
                };
                window.Notification = AndroidNotification;
              window.enableNotifications = function () {
                if (Bridge.isPermissionGranted()) {
                  if (window.Swal) Swal.fire({icon:'success', title:'নোটিফিকেশন চালু আছে', background:'#111827', color:'#f8fafc'});
                  return;
                }
                Bridge.requestPermission();
              };
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    inner class NotificationBridge {
        @JavascriptInterface
        fun isPermissionGranted(): Boolean = notificationsEnabled()

        @JavascriptInterface
        fun requestPermission() {
            runOnUiThread {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        @JavascriptInterface
        fun showNotification(title: String, body: String) {
            if (!notificationsEnabled()) return
            val notification = NotificationCompat.Builder(this@MainActivity, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(this@MainActivity)
                .notify(System.currentTimeMillis().toInt(), notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "twox_sports_notifications"
    }
}
