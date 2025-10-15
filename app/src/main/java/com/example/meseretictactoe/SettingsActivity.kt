package com.example.meseretictactoe

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.RadioButton
import android.widget.RadioGroup
import com.example.meseretictactoe.R

class SettingsActivity : AppCompatActivity() {

    private lateinit var difficultyRadioGroup: RadioGroup
    private lateinit var saveButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        difficultyRadioGroup = findViewById(R.id.difficultyRadioGroup)
        saveButton = findViewById(R.id.saveButton)

        // Call the new function to pre-select the saved difficulty
        loadDifficulty()

        // Make the save button appear when a difficulty is chosen
        difficultyRadioGroup.setOnCheckedChangeListener { group, checkedId ->
            saveButton.visibility = View.VISIBLE
        }

        saveButton.setOnClickListener {
            // Find which radio button was selected
            val selectedRadioButtonId = difficultyRadioGroup.checkedRadioButtonId
            val selectedRadioButton: RadioButton = findViewById(selectedRadioButtonId)
            val selectedDifficulty = selectedRadioButton.text.toString()

            // Save the selected difficulty
            val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
            with(sharedPrefs.edit()) {
                putString("DIFFICULTY_LEVEL", selectedDifficulty)
                apply() // apply saves the data
            }

            // Close the settings activity and go back to the main screen
            finish()
        }
    }

    // ### START OF NEW FUNCTION ###
    private fun loadDifficulty() {
        val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
        val savedDifficulty = sharedPrefs.getString("DIFFICULTY_LEVEL", "Easy")

        // Find the correct radio button and check it
        when (savedDifficulty) {
            "Easy" -> findViewById<RadioButton>(R.id.easyRadioButton).isChecked = true
            "Medium" -> findViewById<RadioButton>(R.id.mediumRadioButton).isChecked = true
            "Hard" -> findViewById<RadioButton>(R.id.hardRadioButton).isChecked = true
        }
    }
    // ### END OF NEW FUNCTION ###
}