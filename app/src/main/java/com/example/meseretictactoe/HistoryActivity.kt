package com.example.meseretictactoe

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.widget.ImageButton
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class HistoryActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        val historyRecyclerView: RecyclerView = findViewById(R.id.historyRecyclerView)
        val backButton: ImageButton = findViewById(R.id.backButton) // ### NEW ###
        val gameRecords = loadGameRecords()

        historyRecyclerView.layoutManager = LinearLayoutManager(this)
        historyRecyclerView.adapter = HistoryAdapter(gameRecords)

        backButton.setOnClickListener {
            finish()
        }
    }

    // Generative AI Used: ChatGPT (OpenAI, October 14, 2025)
    // Purpose: Load game history records from SharedPreferences and return it as array of GameRecord
    // Prompt: "Write a kotlin function to load game history records from SharedPreferences and return it as array of GameRecord"
    private fun loadGameRecords(): List<GameRecord> {
        val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
        val gson = Gson()
        val json = sharedPrefs.getString("GAME_HISTORY", null)
        val type = object : TypeToken<List<GameRecord>>() {}.type
        return gson.fromJson(json, type) ?: emptyList()
    }
}