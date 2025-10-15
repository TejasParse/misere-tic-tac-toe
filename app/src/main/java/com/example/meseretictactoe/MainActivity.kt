package com.example.meseretictactoe

import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import com.example.meseretictactoe.R

class MainActivity : AppCompatActivity() {

    private lateinit var difficultyTextView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        difficultyTextView = findViewById(R.id.difficultyTextView)

        val playComputerButton: Button = findViewById(R.id.playComputerButton)
        val playFriendButton: Button = findViewById(R.id.playFriendButton)
        val settingsButton: ImageButton = findViewById(R.id.settingsButton)
        val historyButton: ImageButton = findViewById(R.id.historyButton)

        settingsButton.setOnClickListener {
            val intent = Intent(this, SettingsActivity::class.java)
            startActivity(intent)
        }

        // ### START OF CHANGE ###
        playComputerButton.setOnClickListener {
            val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
            val difficulty = sharedPrefs.getString("DIFFICULTY_LEVEL", "Easy")

            val intent = Intent(this, GameActivity::class.java)
            intent.putExtra("DIFFICULTY_LEVEL", difficulty)
            startActivity(intent)
        }
        // ### END OF CHANGE ###

        playFriendButton.setOnClickListener {
            Toast.makeText(this, "Play with a Friend clicked!", Toast.LENGTH_SHORT).show()
        }
        historyButton.setOnClickListener {
            val intent = Intent(this, HistoryActivity::class.java)
            startActivity(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        loadDifficulty()
    }

    private fun loadDifficulty() {
        val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
        val difficulty = sharedPrefs.getString("DIFFICULTY_LEVEL", "Easy")
        difficultyTextView.text = "Difficulty: $difficulty"
    }
}