package com.example.meseretictactoe

import android.content.Context
import android.content.Intent
import android.graphics.Color
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
class GameActivity : AppCompatActivity() {
    private lateinit var statusTextView: TextView
    private lateinit var gameGrid: GridLayout
    private lateinit var playAgainButton: Button
    private lateinit var backToHomeButton: Button
    private lateinit var backButton: ImageButton
    private lateinit var resetButton: ImageButton
    private lateinit var exitDialog: ConstraintLayout
    private lateinit var resetDialog: ConstraintLayout
    private lateinit var dialogButtonYes: Button
    private lateinit var dialogButtonNo: Button
    private lateinit var resetDialogButtonYes: Button
    private lateinit var resetDialogButtonNo: Button
    private lateinit var settingsButtonGame: ImageButton
    private lateinit var difficultyTextViewGame: TextView
    private lateinit var loaderTextView: TextView
    private var isInitialLoad = true
    private var board = Array(9) { ' ' }
    private var isPlayerTurn = true
    private var isGameActive = true
    private lateinit var difficulty: String
    private lateinit var opponentType: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_game)

        opponentType = intent.getStringExtra("OPPONENT_TYPE") ?: "Computer"
        difficulty = "N/A"
        statusTextView = findViewById(R.id.statusTextView)
        gameGrid = findViewById(R.id.gameGrid)
        playAgainButton = findViewById(R.id.playAgainButton)
        backToHomeButton = findViewById(R.id.backToHomeButton)
        backButton = findViewById(R.id.backButton)
        resetButton = findViewById(R.id.resetButton)
        exitDialog = findViewById(R.id.exitDialog)
        resetDialog = findViewById(R.id.resetDialog)
        dialogButtonYes = findViewById(R.id.dialogButtonYes)
        dialogButtonNo = findViewById(R.id.dialogButtonNo)
        resetDialogButtonYes = findViewById(R.id.resetDialogButtonYes)
        resetDialogButtonNo = findViewById(R.id.resetDialogButtonNo)
        settingsButtonGame = findViewById(R.id.settingsButtonGame)
        difficultyTextViewGame = findViewById(R.id.difficultyTextViewGame)
        loaderTextView = findViewById(R.id.loaderTextView)

        if (opponentType == "Computer") {
            settingsButtonGame.visibility = View.VISIBLE
            difficultyTextViewGame.visibility = View.VISIBLE
            loadDifficulty()
        }

        createBoard()
        setupListeners()
        updateStatusText()
        isInitialLoad = true
    }
    private fun loadDifficulty() {
        val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
        difficulty = sharedPrefs.getString("DIFFICULTY_LEVEL", "Easy") ?: "Easy"
        difficultyTextViewGame.text = "Difficulty: $difficulty"
    }
    override fun onResume() {
        super.onResume()

        if (opponentType == "Computer" && !isInitialLoad) {
            val oldDifficulty = difficulty

            loaderTextView.visibility = View.VISIBLE

            Handler(Looper.getMainLooper()).postDelayed({
                loadDifficulty()
                loaderTextView.visibility = View.GONE

                if (oldDifficulty != difficulty) {
                    Toast.makeText(this, "Difficulty changed to $difficulty", Toast.LENGTH_SHORT).show()
                }
            }, 500)
        }
        isInitialLoad = false
    }

    private fun setupListeners() {
        playAgainButton.setOnClickListener { resetGame() }
        backToHomeButton.setOnClickListener { finish() }
        backButton.setOnClickListener { handleBackButtonPress() }
        resetButton.setOnClickListener { handleResetButtonPress() }
        dialogButtonYes.setOnClickListener { finish() }
        dialogButtonNo.setOnClickListener { exitDialog.visibility = View.GONE }
        resetDialogButtonYes.setOnClickListener {
            resetGame()
            resetDialog.visibility = View.GONE
        }
        resetDialogButtonNo.setOnClickListener {
            resetDialog.visibility = View.GONE
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleOnBackPressed()
            }
        })

        settingsButtonGame.setOnClickListener {
            val intent = Intent(this, SettingsActivity::class.java)
            startActivity(intent)
        }
    }

    private fun onCellClicked(view: View) {
        if (!isGameActive) return

        val cell = view as Button
        val tag = cell.tag as Int

        if (board[tag] == ' ') {
            val currentPlayer = if (isPlayerTurn) GameLogic.PLAYER_X else GameLogic.PLAYER_O
            board[tag] = currentPlayer
            cell.text = currentPlayer.toString()

            if (currentPlayer == GameLogic.PLAYER_X) {
                cell.setTextColor(ContextCompat.getColor(this, R.color.button_background))
            } else {
                cell.setTextColor(ContextCompat.getColor(this, R.color.computer_o_color))
            }

            isPlayerTurn = !isPlayerTurn
            checkGameState()
        }
    }

    private fun checkGameState() {
        val winner = GameLogic.checkWinner(board)
        if (winner != "IN_PROGRESS") {
            endGame(winner)
        } else if (!isPlayerTurn && opponentType == "Computer") {
            computerTurn()
        } else {
            updateStatusText()
            isGameActive = true
        }
    }

    private fun computerTurn() {
        statusTextView.text = "Computer is thinking..."
        isGameActive = false

        Handler(Looper.getMainLooper()).postDelayed({
            val move = GameLogic.getComputerMove(board, difficulty)
            if (move != -1) {
                board[move] = GameLogic.PLAYER_O
                val cell = gameGrid.findViewWithTag<Button>(move)
                cell.text = GameLogic.PLAYER_O.toString()
                cell.setTextColor(ContextCompat.getColor(this, R.color.computer_o_color))
                isPlayerTurn = true
                checkGameState()
            }
        }, 1000)
    }

    private fun endGame(winner: String) {
        isGameActive = false
        val winnerName: String
        val resultText: String

        when (winner) {
            "X_WINS" -> {
                resultText = if (opponentType == "Computer") "You" else "Player X"
                winnerName = "$resultText Wins!"
            }
            "O_WINS" -> {
                resultText = if (opponentType == "Computer") "Computer" else "Player O"
                winnerName = "$resultText Wins!"
            }
            else -> {
                resultText = "Draw"
                winnerName = "It's a Tie!"
            }
        }

        statusTextView.text = winnerName
        playAgainButton.visibility = View.VISIBLE
        backToHomeButton.visibility = View.VISIBLE

        if (opponentType == "Computer") {
            settingsButtonGame.visibility = View.GONE
        }

        saveGameRecord(resultText)
    }

    // Generative AI Used: ChatGPT (OpenAI, October 25, 2025)
    // Purpose: Reset all variables related to game
    // Prompt: "Write a kotlin function to reset all the game variables and start a new game with empty board"
    private fun resetGame() {
        board = Array(9) { ' ' }
        isGameActive = true
        isPlayerTurn = true
        updateStatusText()
        playAgainButton.visibility = View.GONE
        backToHomeButton.visibility = View.GONE
        for (i in 0 until gameGrid.childCount) {
            (gameGrid.getChildAt(i) as Button).text = ""
        }

        if (opponentType == "Computer") {
            loadDifficulty()
            settingsButtonGame.visibility = View.VISIBLE
        }
    }

    private fun updateStatusText() {
        statusTextView.text = if (isPlayerTurn) "Player X's Turn" else "Player O's Turn"
    }

    private fun saveGameRecord(winner: String) {
        val sdf = SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.getDefault())
        val timestamp = sdf.format(Date())

        val record = GameRecord(
            timestamp = timestamp,
            winner = winner,
            difficulty = if (opponentType == "Computer") difficulty else "N/A",
            opponent = opponentType
        )

        val records = loadGameRecords().toMutableList()
        records.add(0, record)

        val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
        val editor = sharedPrefs.edit()
        val gson = Gson()
        val json = gson.toJson(records)
        editor.putString("GAME_HISTORY", json)
        editor.apply()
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

    private fun handleBackButtonPress() {
        if (isGameActive) { exitDialog.visibility = View.VISIBLE } else { finish() }
    }
    private fun handleResetButtonPress() {
        if (isGameActive) { resetDialog.visibility = View.VISIBLE } else { resetGame() }
    }

    private fun createBoard() {
        val margin = (2 * resources.displayMetrics.density).toInt()

        for (i in 0..8) {
            val cell = Button(this)

            val params = GridLayout.LayoutParams()
            params.rowSpec = GridLayout.spec(i / 3, 1f)
            params.columnSpec = GridLayout.spec(i % 3, 1f)
            params.width = 0
            params.height = 0

            val topMargin = if (i / 3 == 0) margin else 0
            val leftMargin = if (i % 3 == 0) margin else 0
            params.setMargins(leftMargin, topMargin, margin, margin)

            cell.layoutParams = params
            cell.tag = i
            cell.textSize = 40f
            cell.setBackgroundColor(Color.WHITE)
            cell.setOnClickListener { onCellClicked(it) }
            cell.foreground = null

            gameGrid.addView(cell)
        }
    }
}