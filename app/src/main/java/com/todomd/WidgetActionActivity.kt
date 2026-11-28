package com.todomd

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Невидимая Activity: выполняет действие из виджета и сразу закрывается.
 * Так нажатия из виджета работают надёжно на всех версиях Android.
 */
class WidgetActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra("id")
        if (id != null) {
            val store = Store(this)
            when (intent.getStringExtra("act")) {
                "done" -> store.complete(id)
                "restore" -> store.restore(id)
                "star" -> store.toggleStar(id)
                "open" -> startActivity(
                    Intent(this, TaskActivity::class.java)
                        .putExtra("id", id)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        finish()
    }
}
