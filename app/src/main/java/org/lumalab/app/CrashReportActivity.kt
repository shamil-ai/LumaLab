package org.lumalab.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Process
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Standalone :crash process Activity showing exact exception & stack trace
 * with Copy Error and Restart LumaLab actions.
 */
class CrashReportActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val crashText = intent?.getStringExtra(EXTRA_CRASH_TEXT)?.ifBlank { null }
            ?: "Unknown error occurred."

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(36, 72, 36, 48)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val title = TextView(this).apply {
            text = "LumaLab Crash Diagnostic"
            setTextColor(Color.parseColor("#EF4444"))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Saved to Download/lumalab_crash.txt"
            setTextColor(Color.parseColor("#9E9E9E"))
            textSize = 12f
            setPadding(0, 8, 0, 20)
        }
        root.addView(subtitle)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#111111"))
            setPadding(20, 20, 20, 20)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val stackView = TextView(this).apply {
            text = crashText
            setTextColor(Color.parseColor("#E5E5E5"))
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        scroll.addView(stackView)
        root.addView(scroll)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, 24, 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val copyBtn = Button(this).apply {
            text = "Copy Error"
            setBackgroundColor(Color.parseColor("#222222"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("LumaLab Crash", crashText))
                Toast.makeText(this@CrashReportActivity, "Crash log copied", Toast.LENGTH_SHORT).show()
            }
        }
        btnRow.addView(copyBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = 16
        })

        val restartBtn = Button(this).apply {
            text = "Restart LumaLab"
            setBackgroundColor(Color.parseColor("#262626"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val launch = Intent(this@CrashReportActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(launch)
                finish()
                Process.killProcess(Process.myPid())
            }
        }
        btnRow.addView(restartBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        root.addView(btnRow)
        setContentView(root)
    }

    companion object {
        const val EXTRA_CRASH_TEXT = "extra_crash_text"
    }
}
