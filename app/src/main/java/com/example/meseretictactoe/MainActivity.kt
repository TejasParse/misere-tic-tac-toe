package com.example.meseretictactoe

import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.constraintlayout.widget.ConstraintLayout
import com.example.meseretictactoe.R
import android.util.Log
class MainActivity : AppCompatActivity() {

    private lateinit var difficultyTextView: TextView
    private lateinit var opponentChoiceDialog: ConstraintLayout
    private lateinit var onDeviceButton: Button
    private lateinit var twoDeviceButton: Button
    private lateinit var closeChoiceDialogButton: ImageButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        difficultyTextView = findViewById(R.id.difficultyTextView)
        val playComputerButton: Button = findViewById(R.id.playComputerButton)
        val playFriendButton: Button = findViewById(R.id.playFriendButton)
        val settingsButton: ImageButton = findViewById(R.id.settingsButton)
        val historyButton: ImageButton = findViewById(R.id.historyButton)

        opponentChoiceDialog = findViewById(R.id.opponentChoiceDialog)
        onDeviceButton = findViewById(R.id.onDeviceButton)
        twoDeviceButton = findViewById(R.id.twoDeviceButton)
        closeChoiceDialogButton = findViewById(R.id.closeChoiceDialogButton)

        settingsButton.setOnClickListener {
            val intent = Intent(this, SettingsActivity::class.java)
            startActivity(intent)
        }

        playComputerButton.setOnClickListener {
            val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
            val difficulty = sharedPrefs.getString("DIFFICULTY_LEVEL", "Easy")

            val intent = Intent(this, GameActivity::class.java)
            intent.putExtra("OPPONENT_TYPE", "Computer")
            intent.putExtra("DIFFICULTY_LEVEL", difficulty)
            startActivity(intent)
        }

        playFriendButton.setOnClickListener {
            opponentChoiceDialog.visibility = View.VISIBLE
        }

        historyButton.setOnClickListener {
            val intent = Intent(this, HistoryActivity::class.java)
            startActivity(intent)
        }

        onDeviceButton.setOnClickListener {
            val intent = Intent(this, GameActivity::class.java)
            /* Resolve PR #1 tap-test-bluetooth to main: use "Friend_OnDevice" for Vedang's changes */
            intent.putExtra("OPPONENT_TYPE", "Friend_Same_Device")
            startActivity(intent)
            opponentChoiceDialog.visibility = View.GONE
        }

        twoDeviceButton.setOnClickListener {
            /* Resolve PR #1 tap-test-bluetooth to main: use "BluetoothLobbyActivity" for Vedang's changes */
            val intent = Intent(this, BluetoothConnectActivity::class.java)
            startActivity(intent)
            opponentChoiceDialog.visibility = View.GONE
        }

        closeChoiceDialogButton.setOnClickListener {
            opponentChoiceDialog.visibility = View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        loadDifficulty()
    }

    // Generative AI Used: ChatGPT (OpenAI, October 14, 2025)
    // Purpose: Load difficulty from SharedPreferences and accordingly mark checked radio button
    // Prompt: "Write a kotlin function to Load difficulty from SharedPreferences with key DIFFICULTY_LEVEL and accordingly mark the corresponding difficulty button as checked"
    private fun loadDifficulty() {
        val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
        val difficulty = sharedPrefs.getString("DIFFICULTY_LEVEL", "Easy")
        if (::difficultyTextView.isInitialized) {
            difficultyTextView.text = "Difficulty: $difficulty"
        } else {
            Log.e("MainActivity", "difficultyTextView not initialized in loadDifficulty")
        }
    }
}