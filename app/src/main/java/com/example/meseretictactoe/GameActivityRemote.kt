package com.example.meseretictactoe

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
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
import com.example.meseretictactoe.bt.BluetoothService
import com.example.meseretictactoe.bt.BtKeeper

class GameActivityRemote : AppCompatActivity(), BluetoothService.Listener {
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

    private lateinit var pingButton: Button
    private var board = Array(9) { ' ' }
    private var isGameActive = true

    private lateinit var player_symbol: String
    private var current_turn: Int = 0
    private lateinit var opponent_name: String
    private lateinit var your_name: String

    private lateinit var btService: BluetoothService

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_game_remote)

        btService = BtKeeper.service(this)

        player_symbol = intent.getStringExtra("PLAYER_SYMBOL") ?: "X"
        opponent_name = intent.getStringExtra("OPPONENT_NAME") ?: "Opponent"
        your_name = intent.getStringExtra("YOUR_NAME") ?: "Your Name"

        Log.i("Remote Activity", player_symbol+" is the player turn")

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
        pingButton = findViewById(R.id.pingButton)

        createBoard()
        setupListeners()
        updateStatusText()
    }

    private fun setupListeners() {
        playAgainButton.setOnClickListener {
            resetGame()
            sendNewGame()
        }
        backToHomeButton.setOnClickListener {
            finish()
        }
        backButton.setOnClickListener { handleBackButtonPress() }
        resetButton.setOnClickListener {
            Log.i("Reset Button", "Clicked Reset")
            handleResetButtonPress()
        }
        dialogButtonYes.setOnClickListener { finish() }
        dialogButtonNo.setOnClickListener { exitDialog.visibility = View.GONE }
        resetDialogButtonYes.setOnClickListener {
            resetGame()
            sendReset()
            resetDialog.visibility = View.GONE
        }
        resetDialogButtonNo.setOnClickListener {
            resetDialog.visibility = View.GONE
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackButtonPress()
            }
        })

        pingButton.setOnClickListener {
            val ok = btService.send("PING: Received!")
            Toast.makeText(this, "PING: Sent!", Toast.LENGTH_SHORT).show()
        }

    }

    data class SyncPayload(
        val type: String = "sync",
        val player_turn: Int,               // 0 = X, 1 = O
        val board: Array<Array<String>>     // 3x3 matrix of "X","O"," "
    )

    data class ResetPayload(
        val type: String = "reset",
    )

    data class NewGamePayload(
        val type: String = "new_game",
    )

    // Convert our 1D board[0..8] -> 3x3 matrix (strings for JSON friendliness)
    private fun boardTo3x3(): Array<Array<String>> =
        Array(3) { r -> Array(3) { c -> board[r * 3 + c].toString() } }

    // Apply a 3x3 matrix into our 1D board and refresh UI
    private fun apply3x3(b: Array<Array<String>>) {
        for (r in 0 until 3) for (c in 0 until 3) {
            val ch = b[r][c].firstOrNull() ?: ' '
            board[r * 3 + c] = if (ch == 'X' || ch == 'O') ch else ' '
        }
        // repaint grid to match 'board'
        for (i in 0 until gameGrid.childCount) {
            val btn = gameGrid.getChildAt(i) as Button
            val ch = board[i]
            btn.text = if (ch == ' ' ) "" else ch.toString()
            btn.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (ch == 'X') R.color.button_background else R.color.computer_o_color
                )
            )
        }
    }

    // Send the full sync object
    private fun sendSync() {
        val payload = SyncPayload(
            player_turn = current_turn,
            board = boardTo3x3()
        )
        val json = Gson().toJson(payload)
        val ok = btService.send(json)
//        Toast.makeText(this, if (ok) "SYNC sent" else "SYNC send failed", Toast.LENGTH_SHORT).show()
    }

    private fun sendReset() {
        val payload = ResetPayload(
        )
        val json = Gson().toJson(payload)
        val ok = btService.send(json)
    }

    private fun sendNewGame() {
        val payload = NewGamePayload(
        )
        val json = Gson().toJson(payload)
        val ok = btService.send(json)
    }

    private fun onCellClicked(view: View) {
        if (!isGameActive) return

        Log.i("Cell Clicked", "Player Symbol: " + player_symbol + " Current Turn: " + current_turn)

        // Enforce turns based on my symbol vs current_turn
        if (player_symbol == "X" && current_turn == 1) {
            Toast.makeText(this, "Not Your Turn!", Toast.LENGTH_SHORT).show(); return
        }
        if (player_symbol == "O" && current_turn == 0) {
            Toast.makeText(this, "Not Your Turn!", Toast.LENGTH_SHORT).show(); return
        }

        val cell = view as Button
        val idx = cell.tag as Int

        if (board[idx] != ' ') {
            Toast.makeText(this, "Cell taken", Toast.LENGTH_SHORT).show(); return
        }

        // Place my mark
        val ch = if (player_symbol == "X") 'X' else 'O'
        board[idx] = ch
        cell.text = ch.toString()
        cell.setTextColor(
            ContextCompat.getColor(
                this,
                if (ch == 'X') R.color.button_background else R.color.computer_o_color
            )
        )

        // Flip turn locally and update UI
        current_turn = if (current_turn == 0) 1 else 0
        updateStatusText()
        checkGameState()

        // Send the full JSON state so peer mirrors exactly
        sendSync()
    }

    override fun onStart() {
        super.onStart()
        btService.attachListener(this)
    }

    override fun onStop() {
        super.onStop()
        btService.detachListener()     // avoid leaks / duplicate callbacks
    }

    override fun onLog(msg: String) {
//        runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
    }

    override fun onConnected(deviceName: String) {
//        appendLog("Connected (game) to $deviceName")
    }

    override fun onDisconnected() {
        runOnUiThread {
            Toast.makeText(this, "Disconnected", Toast.LENGTH_SHORT).show()
            finish() // go back to lobby if link drops
        }
    }

    override fun onMessageReceived(text: String) {
        val msg = text.trim()
        Log.i("BLUETOOTH", "RECEIVED = $msg")

        // Try to parse a SyncPayload; if it fails, fall back to showing the raw text
        try {
            val payload = Gson().fromJson(msg, SyncPayload::class.java)
            if (payload.type == "sync" && payload.board.size == 3) {
                runOnUiThread {
                    apply3x3(payload.board)
                    current_turn = payload.player_turn
                    updateStatusText()
                    checkGameState()
                    // Optional toast to make it obvious during testing
//                    Toast.makeText(this, "SYNC applied (turn=${current_turn})", Toast.LENGTH_SHORT).show()
                }
                return
            } else if (payload.type == "reset") {
                runOnUiThread {
                    Toast.makeText(this, "Reset Received from Opponent!",Toast.LENGTH_SHORT).show()
                    resetGame()
                }
                return
            } else if (payload.type == "new_game") {
                runOnUiThread {
                    Toast.makeText(this, "Opponent started a new Game!",Toast.LENGTH_SHORT).show()
                    resetGame()
                }
                return
            }
        } catch (_: Exception) {
            // Not JSON (could be PING/PONG during debugging) — ignore parse error
        }

        // Fallback: surface any non-JSON test messages (PING/PONG)
        runOnUiThread { Toast.makeText(this, "$msg", Toast.LENGTH_SHORT).show() }
    }

    private fun checkGameState() {
        val winner = GameLogic.checkWinner(board)
        if (winner != "IN_PROGRESS") {
            endGame(winner)
        }
    }

    private fun endGame(winner: String) {
        isGameActive = false

        val winner_symbol = if (winner == "O_WINS") "O" else "X"
        var winnerName = if (winner_symbol == player_symbol) your_name else opponent_name

        val resultText: String

        when (winner) {
            "X_WINS" -> {
                winnerName = if (winner_symbol == player_symbol) your_name else opponent_name
                resultText = if (winner_symbol == player_symbol) "You Win!" else "$opponent_name Wins!"
            }
            "O_WINS" -> {
                winnerName = if (winner_symbol == player_symbol) your_name else opponent_name
                resultText = if (winner_symbol == player_symbol) "You Win!" else "$opponent_name Wins!"
            }
            else -> {
                winnerName = "Draw"
                resultText = "It's a Tie!"
            }
        }

        Log.i("Finish Game", "Found winner! : " + resultText)

        statusTextView.text = resultText
        playAgainButton.visibility = View.VISIBLE
        backToHomeButton.visibility = View.VISIBLE
        saveGameRecord(winnerName)
    }

    private fun resetGame() {
        board = Array(9) { ' ' }
        isGameActive = true
        current_turn = 0   // X starts after reset
        updateStatusText()
        playAgainButton.visibility = View.GONE
        backToHomeButton.visibility = View.GONE
        for (i in 0 until gameGrid.childCount) {
            (gameGrid.getChildAt(i) as Button).text = ""
        }
    }

    private fun updateStatusText() {
        val symbol  = if (current_turn == 0) "X" else "O"
        val name = if (symbol == player_symbol) "Your" else opponent_name
        statusTextView.text = "$name Turn  •  You are $player_symbol"
    }

    private fun saveGameRecord(winner: String) {

        Log.i("Finish Game", "Saving Game")
//        return

        val sdf = SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.getDefault())
        val timestamp = sdf.format(Date())

        val record = GameRecord(
            timestamp = timestamp,
            winner = winner,
            difficulty = "N/A",
            opponent = opponent_name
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
        Log.i("Reset", "Clicked Reset button")
        if (isGameActive) { resetDialog.visibility = View.VISIBLE } else {
            resetGame()
            sendReset()
        }
    }
    private fun createBoard() {
        for (i in 0..8) {
            val cell = Button(this)
            cell.layoutParams = ViewGroup.LayoutParams(250, 250)
            cell.tag = i
            cell.textSize = 40f
            cell.setOnClickListener { onCellClicked(it) }
            gameGrid.addView(cell)
        }
    }
}