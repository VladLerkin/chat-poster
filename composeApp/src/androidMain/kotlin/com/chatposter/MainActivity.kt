package com.chatposter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.chatposter.bridge.AndroidGoBridge
import com.chatposter.db.ChatPosterDatabase
import com.chatposter.db.ChatPosterRepository
import com.chatposter.db.DatabaseDriverFactory
import com.chatposter.ui.ChatPosterApp

class MainActivity : ComponentActivity() {
    private val bridge = AndroidGoBridge()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val driver = DatabaseDriverFactory(applicationContext).createDriver()
        val repository = ChatPosterRepository(ChatPosterDatabase(driver))

        setContent {
            ChatPosterApp(
                repository = repository,
                bridge = bridge,
            )
        }
    }

    override fun onDestroy() {
        bridge.shutdown()
        super.onDestroy()
    }
}
