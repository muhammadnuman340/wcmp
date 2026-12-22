package com.numan.wcmp.phonetest

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

/** Something worth locking. */
class NotesActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = SECRET
            textSize = 32f
            setPadding(48, 240, 48, 48)
        })
    }

    companion object {
        const val SECRET = "My secret notes"
    }
}
