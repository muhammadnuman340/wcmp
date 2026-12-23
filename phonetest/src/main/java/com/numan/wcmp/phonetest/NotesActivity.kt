package com.numan.wcmp.phonetest

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.widget.TextView

/** Something worth locking. */
class NotesActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = SECRET
            textSize = 32f
            setBackgroundColor(COLOUR)
            setPadding(48, 240, 48, 48)
        })
    }

    companion object {
        const val SECRET = "My secret notes"

        /** Fills the screen, so that a picture of the screen shows whether anything covers it. */
        val COLOUR = Color.rgb(208, 0, 208)
    }
}
