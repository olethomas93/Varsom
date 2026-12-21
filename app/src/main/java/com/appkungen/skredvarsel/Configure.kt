package com.appkungen.skredvarsel

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.appkungen.varsomwidget.R
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.color.DynamicColors

/** Vises når widgeten legges til eller konfigureres på nytt (langt trykk → Innstillinger). */
class Configure : AppCompatActivity() {
    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var picker: RegionPicker

    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        picker.onPermissionResult(it.values.any { granted -> granted })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            // Åpnet uten widget: vis appen i stedet
            startActivity(Intent(this, ForecastDetailActivity::class.java)); finish(); return
        }
        setContentView(R.layout.activity_configure)
        val root = findViewById<android.view.View>(R.id.configure_root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.updatePadding(top = b.top, bottom = b.bottom); insets
        }
        val toolbar = findViewById<MaterialToolbar>(R.id.configure_toolbar)
        toolbar.setNavigationOnClickListener { finish() }
        toolbar.setOnMenuItemClickListener {
            if (it.itemId == R.id.action_notifications) {
                startActivity(Intent(this, NotificationSettingsActivity::class.java)); true
            } else false
        }
        picker = RegionPicker(this, root, lifecycleScope, permission) { regionId, _, coord ->
            val action = if (coord != null) WidgetConstants.ACTION_SET_COORD else WidgetConstants.ACTION_SET_REGION
            sendBroadcast(Intent(this, VarsomWidgetProvider::class.java).apply {
                this.action = action
                if (coord != null) putExtra("fetchedCoord", coord) else putExtra("selectedRegion", regionId)
            })
            setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
            finish()
        }
    }
}
