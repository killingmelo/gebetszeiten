package de.gebetszeiten.wear

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.runBlocking

/**
 * Minimal on-watch city picker: a plain scrollable list of the curated cities.
 * Tapping a city stores it and refreshes tile + complication once, then the
 * usual zero-wakeup update model carries on with the new location.
 */
class CityPickerActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(32), dp(24), dp(40))
        }

        list.addView(
            TextView(this).apply {
                text = getString(R.string.pick_city)
                setTextColor(ContextCompat.getColor(context, R.color.wear_dim))
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(10))
            },
        )

        fun addRow(label: String, selected: Boolean, onClick: () -> Unit) = list.addView(
            TextView(this).apply {
                text = label
                textSize = 16f
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(10), dp(6), dp(10))
                if (selected) {
                    setTextColor(ContextCompat.getColor(context, R.color.wear_accent))
                    setTypeface(typeface, Typeface.BOLD)
                } else {
                    setTextColor(ContextCompat.getColor(context, R.color.wear_text))
                }
                setOnClickListener { onClick() }
            },
        )

        val current = runBlocking { WearSettings.city(applicationContext) }
        val follows = runBlocking { WearSettings.followsPhone(applicationContext) }
        val phoneCity = runBlocking { WearSettings.phonePlace(applicationContext) }?.city
        // Erste Zeile: dem Telefon folgen (Werkseinstellung). Jede Stadt
        // darunter ist eine eigene Wahl der Uhr und schaltet das ab.
        addRow(
            if (phoneCity == null) getString(R.string.pick_phone) else getString(R.string.pick_phone_city, phoneCity),
            selected = follows,
        ) { followPhone() }
        WearCities.all.forEach { city ->
            addRow(city.name, selected = !follows && city.name == current) { pick(city) }
        }

        setContentView(
            ScrollView(this).apply {
                setBackgroundColor(ContextCompat.getColor(context, R.color.wear_bg))
                isVerticalScrollBarEnabled = true
                addView(list)
            },
        )
    }

    private fun followPhone() {
        launchFollowPhone(applicationContext)
        finish()
    }

    private fun pick(city: WearCity) {
        runBlocking { WearSettings.saveOwnPlace(applicationContext, city) }
        // New location = new times: re-arm the vibration chain.
        runBlocking { WearVibration.reschedule(applicationContext) }
        // One-off refresh so tile and complication show the new location
        // immediately instead of at their next natural validity boundary -
        // derselbe geteilte Anstoss wie in notifyWearOfficialRefreshed
        // (WearRefresh.kt), statt die beiden Aufrufe hier ein weiteres Mal
        // einzeln zu schreiben. Der App-Bildschirm braucht hier nichts: diese
        // Activity beendet sich gleich, und MainActivity.onStart zeichnet
        // beim Zurueckkehren ohnehin neu.
        notifyWearSurfaces(applicationContext)
        finish()
    }
}
