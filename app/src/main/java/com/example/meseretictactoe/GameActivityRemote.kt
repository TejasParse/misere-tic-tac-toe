package com.example.meseretictactoe

import android.content.Context
import android.content.Intent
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
import android.graphics.Color

data class SyncPayload(
    val type: String = "sync",
    val player_turn: Int,
    val board: Array<Array<String>>
)

data class ResetRequestPayload(val type: String = "reset_request")
data class ResetConfirmPayload(val type: String = "reset_confirm")
data class ResetRejectPayload(val type: String = "reset_reject")

data class ResetWithOpponentSymbol(
    val type: String = "reset_with_opponent_turn",
    val opponent_symbol: String
)

data class DisconnectPayload(val type: String = "disconnect")


class GameActivityRemote : AppCompatActivity(), BluetoothService.Listener {
    private lateinit var statusTextView: TextView
    private lateinit var gameGrid: GridLayout
    private lateinit var playAgainButton: Button
    private lateinit var backToHomeButton: Button
    private lateinit var backButton: ImageButton
    private lateinit var resetButton: ImageButton
    private lateinit var exitDialog: ConstraintLayout
    private lateinit var resetDialog: ConstraintLayout
    private lateinit var confirmResetDialog: ConstraintLayout
    private lateinit var dialogButtonYes: Button
    private lateinit var dialogButtonNo: Button
    private lateinit var resetDialogButtonYes: Button
    private lateinit var resetDialogButtonNo: Button
    private lateinit var confirmResetDialogButtonYes: Button
    private lateinit var confirmResetDialogButtonNo: Button
    private lateinit var pingButton: Button
    private var board = Array(9) { ' ' }
    private var isGameActive = true
    private var isResetPending = false
    private lateinit var player_symbol: String
    private var current_turn: Int = 0
    private lateinit var opponent_name: String
    private lateinit var your_name: String

    private lateinit var btService: BluetoothService
    private val gson = Gson()

    private var whoStartsDialog: android.app.AlertDialog? = null


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_game_remote)

        btService = BtKeeper.service(this)

        player_symbol = intent.getStringExtra("PLAYER_SYMBOL") ?: "X"
        opponent_name = intent.getStringExtra("OPPONENT_NAME") ?: "Opponent"
        your_name = intent.getStringExtra("YOUR_NAME") ?: "Your Name"

        Log.i("Remote Activity", "$player_symbol is the player symbol")

        statusTextView = findViewById(R.id.statusTextView)
        gameGrid = findViewById(R.id.gameGrid)
        playAgainButton = findViewById(R.id.playAgainButton)
        backToHomeButton = findViewById(R.id.backToHomeButton)
        backButton = findViewById(R.id.backButton)
        resetButton = findViewById(R.id.resetButton)
        exitDialog = findViewById(R.id.exitDialog)
        resetDialog = findViewById(R.id.resetDialog)
        confirmResetDialog = findViewById(R.id.confirmResetDialog)
        dialogButtonYes = findViewById(R.id.dialogButtonYes)
        dialogButtonNo = findViewById(R.id.dialogButtonNo)
        resetDialogButtonYes = findViewById(R.id.resetDialogButtonYes)
        resetDialogButtonNo = findViewById(R.id.resetDialogButtonNo)
        confirmResetDialogButtonYes = findViewById(R.id.confirmResetDialogButtonYes)
        confirmResetDialogButtonNo = findViewById(R.id.confirmResetDialogButtonNo)
        pingButton = findViewById(R.id.pingButton)

        createBoard()
        setupListeners()
        updateStatusText()
    }

    private fun setupListeners() {
        playAgainButton.setOnClickListener {
            Log.i("Play Again", "Clicked Play Again button")
            handleResetButtonPress()
        }

        backToHomeButton.setOnClickListener {
            sendDisconnect()
            val intent = Intent(this, MainActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            finish()
        }

        backButton.setOnClickListener { handleBackButtonPress() }

        resetButton.setOnClickListener {
            Log.i("Reset Button", "Clicked Reset icon")
            handleResetButtonPress()
        }

        dialogButtonYes.setOnClickListener {
            sendDisconnect()
            val intent = Intent(this, MainActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            finish()
        }
        dialogButtonNo.setOnClickListener { exitDialog.visibility = View.GONE }

        resetDialogButtonYes.setOnClickListener {
            sendResetRequest()
            resetDialog.visibility = View.GONE
        }
        resetDialogButtonNo.setOnClickListener {
            resetDialog.visibility = View.GONE
        }

        confirmResetDialogButtonYes.setOnClickListener {
            sendResetConfirm()
            showWhoStartsDialog()
            confirmResetDialog.visibility = View.GONE
        }
        confirmResetDialogButtonNo.setOnClickListener {
            sendResetReject()
            confirmResetDialog.visibility = View.GONE
            isResetPending = false
            isGameActive = true
//            if (!isGameActive && !isResetPending) {
//                isGameActive = true
//                enableBoardInteraction()
//            }
            updateStatusText()
            Toast.makeText(this, "Reset declined", Toast.LENGTH_SHORT).show()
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

    private fun boardTo3x3(): Array<Array<String>> =
        Array(3) { r -> Array(3) { c -> board[r * 3 + c].toString() } }

    private fun apply3x3(b: Array<Array<String>>) {
        for (r in 0 until 3) for (c in 0 until 3) {
            val ch = b[r][c].firstOrNull() ?: ' '
            board[r * 3 + c] = if (ch == 'X' || ch == 'O') ch else ' '
        }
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
            btn.isClickable = isGameActive && (if (player_symbol == "X") current_turn == 0 else current_turn == 1) && ch == ' '
        }
    }

    private fun sendJson(payload: Any) {
        try {
            val json = gson.toJson(payload)
            if (json.isNotEmpty()) {
                val ok = btService.send(json)
                // Log.d("BLUETOOTH_SEND", "Sent ${payload::class.java.simpleName}: $json - Success: $ok")
            } else {
                Log.w("BLUETOOTH_SEND", "Attempted to send empty JSON for ${payload::class.java.simpleName}")
            }
        } catch (e: Exception) {
            Log.e("BLUETOOTH_SEND", "Error serializing or sending ${payload::class.java.simpleName}", e)
        }
    }

    private fun sendSync() {
        val payload = SyncPayload(
            player_turn = current_turn,
            board = boardTo3x3()
        )
        sendJson(payload)
    }

    private fun sendResetRequest() {
        isResetPending = true
        isGameActive = false
        disableBoardInteraction()
        statusTextView.text = "Reset requested. Waiting..."
        sendJson(ResetRequestPayload())
    }

    private fun sendResetConfirm() {
        sendJson(ResetConfirmPayload())
    }

    private fun sendResetReject() {
        sendJson(ResetRejectPayload())
    }

    private fun sendDisconnect() {
        sendJson(DisconnectPayload())
    }

    private fun sendOpponentSymbol(opponentSymbol: String) {
        sendJson(ResetWithOpponentSymbol(
            opponent_symbol = opponentSymbol
        ))
    }

    private fun onCellClicked(view: View) {
        if (!isGameActive || isResetPending) {
            Log.w("onCellClicked", "Click ignored. Game Active: $isGameActive, Reset Pending: $isResetPending")
            return
        }

        Log.d("Cell Clicked", "Player Symbol: $player_symbol, Current Turn Index: $current_turn (0=X, 1=O)")

        val isMyTurnNow = (player_symbol == "X" && current_turn == 0) || (player_symbol == "O" && current_turn == 1)

        if (!isMyTurnNow) {
            Toast.makeText(this, "Not Your Turn!", Toast.LENGTH_SHORT).show(); return
        }

        val cell = view as Button
        val idx = cell.tag as Int

        if (board[idx] != ' ') {
            Toast.makeText(this, "Cell taken", Toast.LENGTH_SHORT).show(); return
        }

        board[idx] = player_symbol.first()
        cell.text = player_symbol
        cell.setTextColor(
            ContextCompat.getColor(
                this,
                if (player_symbol == "X") R.color.button_background else R.color.computer_o_color
            )
        )
        cell.isClickable = false

        current_turn = if (current_turn == 0) 1 else 0
        updateStatusText()
        disableBoardInteraction()

        val winnerStatus = GameLogic.checkWinner(board)
        if (winnerStatus != "IN_PROGRESS") {
            endGame(winnerStatus)
        } else {
            sendSync()
        }
    }

    override fun onStart() {
        super.onStart()
        btService.attachListener(this)
    }

    override fun onStop() {
        super.onStop()
        if (isFinishing) {
            btService.detachListener()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            btService.detachListener()
            Log.d("GameActivityRemote", "onDestroy: Listener detached as activity is finishing.")
        }
    }


    override fun onLog(msg: String) {
        Log.d("BluetoothServiceLog", msg)
    }

    override fun onConnected(deviceName: String) {
        Log.i("GameActivityRemote", "onConnected callback with device: $deviceName")
        opponent_name = deviceName
        runOnUiThread { updateStatusText() }
    }

    override fun onDisconnected() {
        runOnUiThread {
            if (!isFinishing) {
                Toast.makeText(this, "Connection lost. Opponent left.", Toast.LENGTH_LONG).show()
                Log.w("GameActivityRemote", "onDisconnected callback received.")
                val intent = Intent(this, MainActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                finish()
            }
        }
    }

    fun dismissWhoStartsDialog() {
        try {
            whoStartsDialog?.dismiss()
        } catch (_: Exception) { }
        whoStartsDialog = null
    }

    private fun showWhoStartsDialog() {
        if (whoStartsDialog?.isShowing == true) return

        // Generative AI Used: ChatGPT (OpenAI, October 25, 2025)
        // Purpose: To start a dialog that asks both players a choice on who goes first
        // Prompt: "Write a kotlin code  to start a global dialog that gives the user two options, Me or Opponent that decides who goes first"
        val builder = android.app.AlertDialog.Builder(this)
            .setTitle("Who starts?")
            .setMessage("Choose who will make the first move.")
            .setCancelable(false)
            .setPositiveButton("Me") { dialog, _ ->
                Toast.makeText(this, "You chose to start.", Toast.LENGTH_SHORT).show()
                resetGame("X")
                sendOpponentSymbol("O")
                dialog.dismiss()
                whoStartsDialog = null
            }
            .setNegativeButton("Opponent") { dialog, _ ->
                Toast.makeText(this, "Opponent will start.", Toast.LENGTH_SHORT).show()
                resetGame("O")
                sendOpponentSymbol("X")
                dialog.dismiss()
                whoStartsDialog = null
            }

        whoStartsDialog = builder.create().apply { show() }
    }


    override fun onMessageReceived(text: String) {
        val msg = text.trim()
        Log.i("BLUETOOTH_RECEIVE", "Received raw: $msg")

        try {
            val typeFinder = gson.fromJson(msg, Map::class.java)
            val messageType = typeFinder["type"] as? String

            runOnUiThread {
                when (messageType) {
                    "sync" -> {
                        val payload = gson.fromJson(msg, SyncPayload::class.java)
                        Log.d("BLUETOOTH_RECEIVE", "Processing SyncPayload - Turn: ${payload.player_turn}")
                        apply3x3(payload.board)
                        current_turn = payload.player_turn
                        updateStatusText()
                        enableBoardInteraction()
                        checkGameState()
                    }
                    "reset_request" -> {
                        Log.d("BLUETOOTH_RECEIVE", "Processing ResetRequestPayload")
                        isGameActive = false
                        disableBoardInteraction()
                        statusTextView.text = "Opponent wants to reset"
                        confirmResetDialog.visibility = View.VISIBLE
                    }
                    "reset_confirm" -> {
                        Log.d("BLUETOOTH_RECEIVE", "Processing ResetConfirmPayload")
                        isResetPending = false
//                        resetGame()
                        showWhoStartsDialog()
                        Toast.makeText(this, "Opponent accepted reset.", Toast.LENGTH_SHORT).show()
                    }
                    "reset_reject" -> {
                        Log.d("BLUETOOTH_RECEIVE", "Processing ResetRejectPayload")
                        isResetPending = false
                        isGameActive = true
                        enableBoardInteraction()
                        updateStatusText()
                        Toast.makeText(this, "Opponent declined reset.", Toast.LENGTH_SHORT).show()
                    }
                    "disconnect" -> {
                        Log.d("BLUETOOTH_RECEIVE", "Processing DisconnectPayload")
                        Toast.makeText(this, "Opponent left the game.", Toast.LENGTH_LONG).show()
                        val intent = Intent(this, MainActivity::class.java)
                        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(intent)
                        finish()
                    }
                    "reset_with_opponent_turn" -> {
                        val payload = gson.fromJson(msg, ResetWithOpponentSymbol::class.java)
                        dismissWhoStartsDialog()
                        resetGame(payload.opponent_symbol)
                    }
                    else -> {
                        Log.w("BLUETOOTH_RECEIVE", "Received unknown or unhandled message type: $messageType")
                        if (messageType == null && msg.isNotEmpty()) {
                            Toast.makeText(this, "Received: $msg", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("BLUETOOTH_RECEIVE", "Error parsing message: $msg", e)
            runOnUiThread {
                if (msg.isNotEmpty()) {
                    Toast.makeText(this, "Received: $msg", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun checkGameState() {
        val winnerStatus = GameLogic.checkWinner(board)
        if (winnerStatus != "IN_PROGRESS") {
            if (isGameActive) {
                endGame(winnerStatus)
            }
        } else {
            isGameActive = true
            if ((player_symbol == "X" && current_turn == 0) || (player_symbol == "O" && current_turn == 1)) {
                enableBoardInteraction()
            } else {
                disableBoardInteraction()
            }
        }
    }

    private fun endGame(winnerStatus: String) {
        if (!isGameActive) return

        isGameActive = false
        isResetPending = false
        disableBoardInteraction()

        val resultText: String
        val winnerNameForRecord: String

        when (winnerStatus) {
            "X_WINS" -> {
                resultText = if (player_symbol == "X") "You Win!" else "$opponent_name Wins!"
                winnerNameForRecord = if (player_symbol == "X") your_name else opponent_name
            }
            "O_WINS" -> {
                resultText = if (player_symbol == "O") "You Win!" else "$opponent_name Wins!"
                winnerNameForRecord = if (player_symbol == "O") your_name else opponent_name
            }
            "DRAW" -> {
                resultText = "It's a Tie!"
                winnerNameForRecord = "Draw"
            }
            else -> {
                resultText = "Game Over!"
                winnerNameForRecord = "Unknown"
                Log.e("endGame", "Unknown winnerStatus: $winnerStatus")
            }
        }

        Log.i("Finish Game", "Game Over! Result: $resultText (winnerStatus from checkWinner was $winnerStatus)")

        statusTextView.text = resultText
        playAgainButton.visibility = View.VISIBLE
        backToHomeButton.visibility = View.VISIBLE
        saveGameRecord(winnerNameForRecord)

        val isMyTurnEndedGame = (player_symbol == "X" && current_turn == 1) || (player_symbol == "O" && current_turn == 0)
        if(isMyTurnEndedGame) {
            sendSync()
        }
    }

    // Generative AI Used: ChatGPT (OpenAI, October 25, 2025)
    // Purpose: Reset all variables related to game
    // Prompt: "Write a kotlin function to reset all the game variables and start a new game with empty board"
    private fun resetGame(playerSymbol1: String) {
        Log.i("GameActivityRemote", "resetGame() called.")
        board = Array(9) { ' ' }
        isGameActive = true
        isResetPending = false
        current_turn = 0
        player_symbol = playerSymbol1
        updateStatusText()
        playAgainButton.visibility = View.GONE
        backToHomeButton.visibility = View.GONE
        confirmResetDialog.visibility = View.GONE
        resetDialog.visibility = View.GONE

        for (i in 0 until gameGrid.childCount) {
            val cell = gameGrid.getChildAt(i) as Button
            cell.text = ""
            // cell.setBackgroundColor(Color.WHITE)
        }
        enableBoardInteraction()
        updateStatusText()
    }

    private fun updateStatusText() {
        if (isResetPending) {
            statusTextView.text = "Waiting for opponent response..."
            return
        }
        if (!::player_symbol.isInitialized || player_symbol.isEmpty()) {
            statusTextView.text = "Initializing..."
            return
        }

        val turnSymbol = if (current_turn == 0) "X" else "O"
        val turnPlayerName = if (turnSymbol == player_symbol) "Your" else opponent_name
        statusTextView.text = if (isGameActive) {
            "$turnPlayerName Turn ($turnSymbol)  •  You are $player_symbol"
        } else {
            statusTextView.text
        }
    }


    private fun disableBoardInteraction() {
        for (i in 0 until gameGrid.childCount) {
            (gameGrid.getChildAt(i) as Button).isClickable = false
        }
        Log.d("BoardInteraction", "Board disabled")
    }

    private fun enableBoardInteraction() {
        val isMyTurnNow = isGameActive && !isResetPending &&
                ((player_symbol == "X" && current_turn == 0) || (player_symbol == "O" && current_turn == 1))

        Log.d("BoardInteraction", "Enable check: isGameActive=$isGameActive, isResetPending=$isResetPending, isMyTurnNow=$isMyTurnNow")

        for (i in 0 until gameGrid.childCount) {
            val cell = gameGrid.getChildAt(i) as Button
            cell.isClickable = isMyTurnNow && board[i] == ' '
        }
        if (isMyTurnNow) Log.d("BoardInteraction", "Board enabled for player $player_symbol")
        else Log.d("BoardInteraction", "Board kept disabled (Not my turn or game inactive)")
    }


    private fun saveGameRecord(winner: String) {
        Log.i("Save Game", "Saving record - Winner: $winner")
        val sdf = SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.getDefault())
        val timestamp = sdf.format(Date())

        val record = GameRecord(
            timestamp = timestamp,
            winner = winner,
            difficulty = "N/A",
            opponent = opponent_name
        )

        val records = loadGameRecords().toMutableList()
        if (records.isEmpty() || records.first().timestamp != record.timestamp) {
            records.add(0, record)
            val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
            val editor = sharedPrefs.edit()
            val json = gson.toJson(records)
            editor.putString("GAME_HISTORY", json)
            editor.apply()
            Log.i("Save Game", "Record saved successfully.")
        } else {
            Log.w("Save Game", "Duplicate save attempt detected. Record not saved.")
        }
    }

    // Generative AI Used: ChatGPT (OpenAI, October 14, 2025)
    // Purpose: Load game history records from SharedPreferences and return it as array of GameRecord
    // Prompt: "Write a kotlin function to load game history records from SharedPreferences and return it as array of GameRecord"
    private fun loadGameRecords(): List<GameRecord> {
        return try {
            val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
            val json = sharedPrefs.getString("GAME_HISTORY", null)
            val type = object : TypeToken<List<GameRecord>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (e: Exception) {
            Log.e("Load Game Records", "Error loading game history", e)
            emptyList()
        }
    }

    private fun handleBackButtonPress() {
        if (confirmResetDialog.visibility == View.VISIBLE || resetDialog.visibility == View.VISIBLE) {
            confirmResetDialog.visibility = View.GONE
            resetDialog.visibility = View.GONE
        } else if (exitDialog.visibility == View.VISIBLE) {
            exitDialog.visibility = View.GONE
        }
        else {
            exitDialog.visibility = View.VISIBLE
        }
    }

    private fun handleResetButtonPress() {
        Log.d("Reset Handling", "handleResetButtonPress called. isGameActive=$isGameActive, isResetPending=$isResetPending")
        if (isResetPending) {
            Toast.makeText(this, "Waiting for opponent response...", Toast.LENGTH_SHORT).show()
            return
        }
        resetDialog.visibility = View.VISIBLE
    }

    private fun createBoard() {
        val margin = (2 * resources.displayMetrics.density).toInt()
        gameGrid.removeAllViews()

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
        Log.d("CreateBoard", "Board created with responsive layout.")
    }
}