package com.example.meseretictactoe

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.RadioButton
import android.widget.RadioGroup

class  SettingsActivity : AppCompatActivity() {

    private lateinit var difficultyRadioGroup: RadioGroup
    private lateinit var saveButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        difficultyRadioGroup = findViewById(R.id.difficultyRadioGroup)
        saveButton = findViewById(R.id.saveButton)
        val backButton: ImageButton = findViewById(R.id.backButton)

        loadDifficulty()

        difficultyRadioGroup.setOnCheckedChangeListener { group, checkedId ->
            saveButton.visibility = View.VISIBLE
        }

        saveButton.setOnClickListener {
            val selectedRadioButtonId = difficultyRadioGroup.checkedRadioButtonId
            val selectedRadioButton: RadioButton = findViewById(selectedRadioButtonId)
            val selectedDifficulty = selectedRadioButton.text.toString()

            val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
            with(sharedPrefs.edit()) {
                putString("DIFFICULTY_LEVEL", selectedDifficulty)
                apply()
            }

            finish()
        }

        backButton.setOnClickListener {
            finish()
        }
    }

    // Generative AI Used: ChatGPT (OpenAI, October 14, 2025)
    // Purpose: Load difficulty from SharedPreferences and accordingly mark checked radio button
    // Prompt: "Write a kotlin function to Load difficulty from SharedPreferences with key DIFFICULTY_LEVEL and accordingly mark the corresponding difficulty button as checked"
    private fun loadDifficulty() {
        val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
        val savedDifficulty = sharedPrefs.getString("DIFFICULTY_LEVEL", "Easy")

        when (savedDifficulty) {
            "Easy" -> findViewById<RadioButton>(R.id.easyRadioButton).isChecked = true
            "Medium" -> findViewById<RadioButton>(R.id.mediumRadioButton).isChecked = true
            "Hard" -> findViewById<RadioButton>(R.id.hardRadioButton).isChecked = true
        }
    }
}