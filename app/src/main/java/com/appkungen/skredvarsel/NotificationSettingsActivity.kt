package com.appkungen.skredvarsel

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.appkungen.varsomwidget.R
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.color.DynamicColors

/** Varselinnstillinger fra oppsettskjermen. Viser samme innhold som «Varsler»-fanen. */
class NotificationSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_notification_settings)
        findViewById<MaterialToolbar>(R.id.notif_toolbar).setNavigationOnClickListener { finish() }
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.notif_root)) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom); insets
        }
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.notif_container, NotificationsFragment()).commit()
        }
    }
}
