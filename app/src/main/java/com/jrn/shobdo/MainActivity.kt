package com.jrn.shobdo

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast

/** The little setup screen: enable the keyboard, select it, allow the mic, pick a theme, test. */
class MainActivity : Activity() {

    private val green = Color.parseColor("#006A4E")
    private val red = Color.parseColor("#F42A41")

    private lateinit var tvStep1: TextView
    private lateinit var tvStep2: TextView
    private lateinit var tvStep3: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStep1 = findViewById(R.id.tvStep1)
        tvStep2 = findViewById(R.id.tvStep2)
        tvStep3 = findViewById(R.id.tvStep3)

        findViewById<Button>(R.id.btnStep1).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<Button>(R.id.btnStep2).setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }
        findViewById<Button>(R.id.btnStep3).setOnClickListener {
            if (hasMic()) {
                Toast.makeText(this, "Microphone already allowed ✓", Toast.LENGTH_SHORT).show()
            } else {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            }
        }
        findViewById<Button>(R.id.btnThemeDesh).setOnClickListener {
            Prefs.setThemeId(this, Themes.DESH.id)
            Toast.makeText(this, "Desh theme", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnThemeNight).setOnClickListener {
            Prefs.setThemeId(this, Themes.NIGHT.id)
            Toast.makeText(this, "Night theme", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun hasMic(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun refresh() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.startsWith(packageName) == true

        show(tvStep1, enabled, "✓ Enabled", "Not enabled yet — tick “Bangla Lekho” in the list")
        show(tvStep2, current, "✓ Bangla Lekho is your current keyboard", "Not selected — tap the button and pick Bangla Lekho")
        show(tvStep3, hasMic(), "✓ Microphone allowed", "Needed only for voice typing")
    }

    private fun show(tv: TextView, ok: Boolean, yes: String, no: String) {
        tv.text = if (ok) yes else no
        tv.setTextColor(if (ok) green else red)
    }
}
