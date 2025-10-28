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
import android.graphics.Color

// Define new payload types
data class SyncPayload(
    val type: String = "sync",
    val player_turn: Int,
    val board: Array<Array<String>>
)

// Reset Flow Payloads
data class ResetRequestPayload(val type: String = "reset_request")
data class ResetConfirmPayload(val type: String = "reset_confirm")
data class ResetRejectPayload(val type: String = "reset_reject")

data class ResetWithOpponentSymbol(
    val type: String = "reset_with_opponent_turn",
    val opponent_symbol: String
)

// Payload for graceful disconnect
data class DisconnectPayload(val type: String = "disconnect")

// Keep the old ones for compatibility during transition? Maybe remove later.
// data class ResetPayload(val type: String = "reset") - REMOVED
// data class NewGamePayload(val type: String = "new_game") - REMOVED


class GameActivityRemote : AppCompatActivity(), BluetoothService.Listener {
    private lateinit var statusTextView: TextView
    private lateinit var gameGrid: GridLayout
    private lateinit var playAgainButton: Button
    private lateinit var backToHomeButton: Button
    private lateinit var backButton: ImageButton
    private lateinit var resetButton: ImageButton
    private lateinit var exitDialog: ConstraintLayout
    private lateinit var resetDialog: ConstraintLayout // Dialog asking "Reset Game?" locally
    private lateinit var confirmResetDialog: ConstraintLayout // Dialog asking "Opponent wants to reset. Accept?"
    private lateinit var dialogButtonYes: Button
    private lateinit var dialogButtonNo: Button
    private lateinit var resetDialogButtonYes: Button
    private lateinit var resetDialogButtonNo: Button
    private lateinit var confirmResetDialogButtonYes: Button // New Button
    private lateinit var confirmResetDialogButtonNo: Button  // New Button

    private lateinit var pingButton: Button // Keep for debugging if needed
    private var board = Array(9) { ' ' }
    private var isGameActive = true
    private var isResetPending = false // Track if waiting for opponent's reset confirmation

    private lateinit var player_symbol: String
    private var current_turn: Int = 0
    private lateinit var opponent_name: String
    private lateinit var your_name: String

    private lateinit var btService: BluetoothService
    private val gson = Gson() // Reusable Gson instance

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
        confirmResetDialog = findViewById(R.id.confirmResetDialog) // Find new dialog
        dialogButtonYes = findViewById(R.id.dialogButtonYes)
        dialogButtonNo = findViewById(R.id.dialogButtonNo)
        resetDialogButtonYes = findViewById(R.id.resetDialogButtonYes)
        resetDialogButtonNo = findViewById(R.id.resetDialogButtonNo)
        confirmResetDialogButtonYes = findViewById(R.id.confirmResetDialogButtonYes) // Find new button
        confirmResetDialogButtonNo = findViewById(R.id.confirmResetDialogButtonNo)   // Find new button
        pingButton = findViewById(R.id.pingButton)

        createBoard()
        setupListeners()
        updateStatusText()
    }

    private fun setupListeners() {
        // Play Again button now triggers the reset request flow
        playAgainButton.setOnClickListener {
            Log.i("Play Again", "Clicked Play Again button")
            handleResetButtonPress() // Same logic as reset button
        }

        backToHomeButton.setOnClickListener {
            sendDisconnect() // Notify opponent before leaving
            finish()
        }

        backButton.setOnClickListener { handleBackButtonPress() }

        // Reset icon button
        resetButton.setOnClickListener {
            Log.i("Reset Button", "Clicked Reset icon")
            handleResetButtonPress()
        }

        // --- Exit Dialog ---
        dialogButtonYes.setOnClickListener {
            sendDisconnect() // Notify opponent before leaving
            finish()
        }
        dialogButtonNo.setOnClickListener { exitDialog.visibility = View.GONE }

        // --- Local Reset Confirmation Dialog ---
        resetDialogButtonYes.setOnClickListener {
            // User confirmed THEY want to reset
            sendResetRequest()
            resetDialog.visibility = View.GONE
        }
        resetDialogButtonNo.setOnClickListener {
            resetDialog.visibility = View.GONE
        }

        // --- Remote Reset Confirmation Dialog (New) ---
        confirmResetDialogButtonYes.setOnClickListener {
            // User accepts opponent's reset request
            sendResetConfirm() // Send confirmation back
//            resetGame()        // Reset locally
            showWhoStartsDialog()
            confirmResetDialog.visibility = View.GONE
        }
        confirmResetDialogButtonNo.setOnClickListener {
            // User rejects opponent's reset request
            sendResetReject() // Send rejection back
            confirmResetDialog.visibility = View.GONE
            // Re-enable board if it was disabled and update status
            if (!isGameActive && !isResetPending) { // Check if game wasn't already over
                isGameActive = true
                enableBoardInteraction()
            }
            updateStatusText()
            Toast.makeText(this, "Reset declined", Toast.LENGTH_SHORT).show()
        }

        // --- System Back Button ---
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackButtonPress()
            }
        })

        // --- Ping Button (Optional Debugging) ---
        pingButton.setOnClickListener {
            val ok = btService.send("PING: Received!")
            Toast.makeText(this, "PING: Sent!", Toast.LENGTH_SHORT).show()
        }
    }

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
            // Ensure button clickability matches game state after applying board
            btn.isClickable = isGameActive && (if (player_symbol == "X") current_turn == 0 else current_turn == 1) && ch == ' '
        }
    }

    // --- Send Helper Functions ---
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
        isResetPending = true // Mark that we are waiting for confirmation
        isGameActive = false // Disable board while waiting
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
    // --- End Send Helper Functions ---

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

        // Enforce turns based on my symbol vs current_turn index
        val isMyTurnNow = (player_symbol == "X" && current_turn == 0) || (player_symbol == "O" && current_turn == 1)

        if (!isMyTurnNow) {
            Toast.makeText(this, "Not Your Turn!", Toast.LENGTH_SHORT).show(); return
        }

        val cell = view as Button
        val idx = cell.tag as Int

        if (board[idx] != ' ') {
            Toast.makeText(this, "Cell taken", Toast.LENGTH_SHORT).show(); return
        }

        // Place my mark
        // val ch = if (player_symbol == "X") 'X' else 'O' // Already have player_symbol
        board[idx] = player_symbol.first() // Use player_symbol directly
        cell.text = player_symbol
        cell.setTextColor(
            ContextCompat.getColor(
                this,
                if (player_symbol == "X") R.color.button_background else R.color.computer_o_color
            )
        )
        cell.isClickable = false // Make clicked cell unclickable immediately

        // Flip turn locally and update UI *before* sending sync
        current_turn = if (current_turn == 0) 1 else 0
        updateStatusText()
        disableBoardInteraction() // Disable board until opponent moves

        // Check game state *after* making the move
        val winnerStatus = GameLogic.checkWinner(board) // Use the standard checkWinner
        if (winnerStatus != "IN_PROGRESS") {
            endGame(winnerStatus) // Pass the status string (e.g., "X_WINS", "O_WINS", "DRAW")
        } else {
            // Game continues, enable opponent's turn conceptually, send state
            sendSync()
        }
    }

    // --- BluetoothService Listener Methods ---
    override fun onStart() {
        super.onStart()
        btService.attachListener(this)
    }

    override fun onStop() {
        super.onStop()
        // Detach listener only if activity is finishing to allow state retention on config change
        if (isFinishing) {
            btService.detachListener()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Ensure listener is detached if finishing
        if (isFinishing) {
            btService.detachListener()
            Log.d("GameActivityRemote", "onDestroy: Listener detached as activity is finishing.")
        }
    }


    override fun onLog(msg: String) {
        // Optional: Show logs as toasts for debugging
        // runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
        Log.d("BluetoothServiceLog", msg)
    }

    override fun onConnected(deviceName: String) {
        // Connection is established in the lobby, this might not be called here unless reconnecting.
        Log.i("GameActivityRemote", "onConnected callback with device: $deviceName")
        opponent_name = deviceName // Update opponent name if reconnected
        runOnUiThread { updateStatusText() } // Refresh UI in case opponent name changed
    }

    override fun onDisconnected() {
        runOnUiThread {
            if (!isFinishing) { // Avoid showing toast if we initiated the disconnect
                Toast.makeText(this, "Connection lost. Opponent left.", Toast.LENGTH_LONG).show()
                Log.w("GameActivityRemote", "onDisconnected callback received.")
                // Maybe show a dialog or specific screen instead of just finishing?
                finish() // Close the game screen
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
        if (whoStartsDialog?.isShowing == true) return // prevent duplicates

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

        // Use a generic map to check the "type" field first
        try {
            val typeFinder = gson.fromJson(msg, Map::class.java)
            val messageType = typeFinder["type"] as? String

            runOnUiThread { // Ensure UI updates happen on the main thread
                when (messageType) {
                    "sync" -> {
                        val payload = gson.fromJson(msg, SyncPayload::class.java)
                        Log.d("BLUETOOTH_RECEIVE", "Processing SyncPayload - Turn: ${payload.player_turn}")
                        apply3x3(payload.board)
                        current_turn = payload.player_turn
                        updateStatusText()
                        enableBoardInteraction() // Enable board for my turn if applicable
                        checkGameState() // Check if the received state ended the game
                    }
                    "reset_request" -> {
                        Log.d("BLUETOOTH_RECEIVE", "Processing ResetRequestPayload")
                        isGameActive = false // Disable board while confirming
                        disableBoardInteraction()
                        statusTextView.text = "Opponent wants to reset"
                        confirmResetDialog.visibility = View.VISIBLE
                    }
                    "reset_confirm" -> {
                        Log.d("BLUETOOTH_RECEIVE", "Processing ResetConfirmPayload")
                        isResetPending = false // No longer pending
//                        resetGame()
                        showWhoStartsDialog()
                        Toast.makeText(this, "Opponent accepted reset.", Toast.LENGTH_SHORT).show()
                    }
                    "reset_reject" -> {
                        Log.d("BLUETOOTH_RECEIVE", "Processing ResetRejectPayload")
                        isResetPending = false // No longer pending
                        // Re-enable board and update status
                        isGameActive = true // Assuming game was active before reset request
                        enableBoardInteraction()
                        updateStatusText()
                        Toast.makeText(this, "Opponent declined reset.", Toast.LENGTH_SHORT).show()
                    }
                    "disconnect" -> {
                        Log.d("BLUETOOTH_RECEIVE", "Processing DisconnectPayload")
                        Toast.makeText(this, "Opponent left the game.", Toast.LENGTH_LONG).show()
                        finish() // Close the activity
                    }
                    "reset_with_opponent_turn" -> {
                        val payload = gson.fromJson(msg, ResetWithOpponentSymbol::class.java)
                        dismissWhoStartsDialog()
                        resetGame(payload.opponent_symbol)
                    }
                    else -> {
                        // Handle potential older payloads or unknown types if necessary
                        Log.w("BLUETOOTH_RECEIVE", "Received unknown or unhandled message type: $messageType")
                        // Fallback for simple text messages (like PING)
                        if (messageType == null && msg.isNotEmpty()) {
                            Toast.makeText(this, "Received: $msg", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("BLUETOOTH_RECEIVE", "Error parsing message: $msg", e)
            runOnUiThread {
                // Show PING/PONG or raw message if JSON parsing fails
                if (msg.isNotEmpty()) {
                    Toast.makeText(this, "Received: $msg", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    // --- End BluetoothService Listener Methods ---

    private fun checkGameState() {
        val winnerStatus = GameLogic.checkWinner(board) // e.g., "X_WINS", "O_WINS", "DRAW"
        if (winnerStatus != "IN_PROGRESS") {
            // Check if game wasn't already marked as inactive (e.g., by receiving opponent's winning move)
            if (isGameActive) {
                endGame(winnerStatus)
            }
        } else {
            // Game continues
            isGameActive = true
            // Ensure board interaction reflects whose turn it is
            if ((player_symbol == "X" && current_turn == 0) || (player_symbol == "O" && current_turn == 1)) {
                enableBoardInteraction()
            } else {
                disableBoardInteraction()
            }
        }
    }

    /**
     * Ends the game based on the status string from GameLogic.checkWinner.
     * @param winnerStatus "X_WINS", "O_WINS", or "DRAW".
     */
    private fun endGame(winnerStatus: String) {
        if (!isGameActive) return // Avoid ending the game multiple times

        isGameActive = false
        isResetPending = false // Reset is no longer pending if game ends
        disableBoardInteraction()

        val resultText: String
        val winnerNameForRecord: String // Who won for the history record

        when (winnerStatus) {
            "X_WINS" -> { // Remember: In Misere, X making 3 means O WINS the game.
                val actualWinnerSymbol = 'O'
                resultText = if (player_symbol == "O") "You Win!" else "$opponent_name Wins!"
                winnerNameForRecord = if (player_symbol == "O") your_name else opponent_name
            }
            "O_WINS" -> { // O making 3 means X WINS the game.
                val actualWinnerSymbol = 'X'
                resultText = if (player_symbol == "X") "You Win!" else "$opponent_name Wins!"
                winnerNameForRecord = if (player_symbol == "X") your_name else opponent_name
            }
            "DRAW" -> {
                resultText = "It's a Tie!"
                winnerNameForRecord = "Draw"
            }
            else -> { // Should not happen with current GameLogic
                resultText = "Game Over!"
                winnerNameForRecord = "Unknown"
                Log.e("endGame", "Unknown winnerStatus: $winnerStatus")
            }
        }

        Log.i("Finish Game", "Game Over! Result: $resultText (winnerStatus from checkWinner was $winnerStatus)")

        statusTextView.text = resultText
        playAgainButton.visibility = View.VISIBLE
        backToHomeButton.visibility = View.VISIBLE
        saveGameRecord(winnerNameForRecord) // Save using the actual winner's name or "Draw"

        // Send final state sync only if I made the move that ended the game
        val isMyTurnEndedGame = (player_symbol == "X" && current_turn == 1) || (player_symbol == "O" && current_turn == 0)
        if(isMyTurnEndedGame) {
            sendSync()
        }
    }


    /**
     * Resets the game state locally. Triggered by receiving ResetConfirm or accepting opponent's request.
     */
    private fun resetGame(playerSymbol1: String) {
        Log.i("GameActivityRemote", "resetGame() called.")
        board = Array(9) { ' ' }
        isGameActive = true
        isResetPending = false // Reset is done
        current_turn = 0   // X always starts after reset
        player_symbol = playerSymbol1
        updateStatusText()
        playAgainButton.visibility = View.GONE
        backToHomeButton.visibility = View.GONE
        confirmResetDialog.visibility = View.GONE // Ensure confirmation dialog is hidden
        resetDialog.visibility = View.GONE      // Ensure local reset dialog is hidden

        // Clear board UI and re-enable interaction
        for (i in 0 until gameGrid.childCount) {
            val cell = gameGrid.getChildAt(i) as Button
            cell.text = ""
            // cell.setBackgroundColor(Color.WHITE) // Background is likely handled by styles/theme now
        }
        enableBoardInteraction() // Enable based on new game state (X's turn)
        updateStatusText() // Update status to show X's turn
    }

    private fun updateStatusText() {
        if (isResetPending) {
            statusTextView.text = "Waiting for opponent response..."
            return
        }
        if (!::player_symbol.isInitialized || player_symbol.isEmpty()) {
            // Handle state before initialization if necessary
            statusTextView.text = "Initializing..."
            return
        }

        val turnSymbol = if (current_turn == 0) "X" else "O"
        val turnPlayerName = if (turnSymbol == player_symbol) "Your" else opponent_name
        statusTextView.text = if (isGameActive) {
            "$turnPlayerName Turn ($turnSymbol)  •  You are $player_symbol"
        } else {
            // Keep the final game result text if game is not active
            statusTextView.text // Or could set explicitly: "Game Over! $resultText" from endGame
        }
    }


    // --- Board Interaction Enable/Disable ---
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
            // Enable click only if it's my turn AND the cell is empty
            cell.isClickable = isMyTurnNow && board[i] == ' '
        }
        if (isMyTurnNow) Log.d("BoardInteraction", "Board enabled for player $player_symbol")
        else Log.d("BoardInteraction", "Board kept disabled (Not my turn or game inactive)")
    }
    // --- End Board Interaction ---


    private fun saveGameRecord(winner: String) {
        Log.i("Save Game", "Saving record - Winner: $winner")
        val sdf = SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.getDefault())
        val timestamp = sdf.format(Date())

        val record = GameRecord(
            timestamp = timestamp,
            winner = winner, // Should be "Your Name", "Opponent Name", or "Draw"
            difficulty = "N/A",
            opponent = opponent_name // Save opponent's discovered Bluetooth name
        )

        val records = loadGameRecords().toMutableList()
        // Prevent duplicate saves if endGame is somehow called twice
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
            // Dismiss dialogs first if they are open
            confirmResetDialog.visibility = View.GONE
            resetDialog.visibility = View.GONE
        } else if (exitDialog.visibility == View.VISIBLE) {
            exitDialog.visibility = View.GONE
        }
        else {
            exitDialog.visibility = View.VISIBLE // Show exit confirmation
        }
    }

    private fun handleResetButtonPress() {
        Log.d("Reset Handling", "handleResetButtonPress called. isGameActive=$isGameActive, isResetPending=$isResetPending")
        if (isResetPending) {
            Toast.makeText(this, "Waiting for opponent response...", Toast.LENGTH_SHORT).show()
            return
        }
        // Show the local confirmation dialog ("Are you sure YOU want to reset?")
        resetDialog.visibility = View.VISIBLE
    }

    private fun createBoard() {
        // Use the same responsive logic as GameActivity
        val margin = (2 * resources.displayMetrics.density).toInt()
        gameGrid.removeAllViews() // Clear previous views if any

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
            cell.setBackgroundColor(Color.WHITE) // Or use a drawable resource
            cell.setOnClickListener { onCellClicked(it) }
            cell.foreground = null // Ensure no default foreground obstructs text

            gameGrid.addView(cell)
        }
        Log.d("CreateBoard", "Board created with responsive layout.")
    }
}