package com.example.meseretictactoe

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.graphics.Color // Import Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue // Import this
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


class BluetoothGameActivity : AppCompatActivity() {

    private val TAG = "BluetoothGameActivity"

    // UI Elements
    private lateinit var statusTextView: TextView
    private lateinit var gameGrid: GridLayout
    private lateinit var backButton: ImageButton
    private lateinit var resetButton: ImageButton
    private lateinit var exitDialog: ConstraintLayout
    private lateinit var resetDialog: ConstraintLayout
    private lateinit var dialogButtonYes: Button
    private lateinit var dialogButtonNo: Button
    private lateinit var resetDialogButtonYes: Button
    private lateinit var resetDialogButtonNo: Button

    private lateinit var endGameButtonsLayout: LinearLayout
    private lateinit var playAgainButton: Button
    private lateinit var backToHomeButton: Button

    // Game State
    private var bluetoothService: BluetoothConnectionService? = null
    private var currentGameMessage: GameMessage? = null
    private val gson = Gson()
    private var isGameActive = false
    private var amIHost = false
    private lateinit var myPlayerChar: String
    private lateinit var opponentPlayerChar: String
    private var isInitialChoicePending = false
    private var gameEndedAndSaved = false


    // Handler for messages from BluetoothConnectionService
    private val handler = Handler(Looper.getMainLooper()) { msg ->
        if (isFinishing || isDestroyed) {
            Log.w(TAG, "Handler received message ${msg.what} but activity is finishing/destroyed. Ignoring.")
            return@Handler true
        }

        when (msg.what) {
            BluetoothConnectionService.MESSAGE_STATE_CHANGE -> {
                Log.d(TAG,"Handler: MESSAGE_STATE_CHANGE received: ${msg.arg1} (Previous: ${msg.arg2})")
                when (msg.arg1) {
                    BluetoothConnectionService.STATE_NONE -> {
                        statusTextView.text = "Connection lost"
                        if (!isFinishing) Toast.makeText(this, "Connection lost", Toast.LENGTH_SHORT).show()
                        isGameActive = false
                        disableBoard()
                        endGameButtonsLayout.visibility = View.VISIBLE
                        resetButton.visibility = View.GONE
                        playAgainButton.text = "New Game (Exit)"
                        gameEndedAndSaved = false
                    }
                    BluetoothConnectionService.STATE_CONNECTED -> {
                        if (currentGameMessage == null && !isInitialChoicePending) {
                            statusTextView.text = if (amIHost) "Connected. Choose first player..." else "Connected. Waiting for Host..."
                        } else if (currentGameMessage != null) {
                            Log.i(TAG, "Handler: Reconnected while game state exists.")
                            if (::myPlayerChar.isInitialized) updateUIFromMessage(currentGameMessage!!)
                        }
                    }
                    BluetoothConnectionService.STATE_LISTEN -> {
                        statusTextView.text = "Connection Lost (Listening)"
                        isGameActive = false
                        disableBoard()
                        gameEndedAndSaved = false
                    }
                    BluetoothConnectionService.STATE_CONNECTING -> {
                        statusTextView.text = "Reconnecting..."
                    }
                }
            }
            BluetoothConnectionService.MESSAGE_READ -> {
                val readMessage = msg.obj as String
                Log.d(TAG, "Handler: MESSAGE_READ received (${msg.arg1} bytes).")
                try {
                    val receivedGameMessage = gson.fromJson(readMessage, GameMessage::class.java)
                    handleReceivedMessage(receivedGameMessage)
                } catch (e: JsonSyntaxException) {
                    Log.e(TAG, "Handler: Invalid JSON received: $readMessage", e)
                    if (!isFinishing) Toast.makeText(this, "Received invalid game data", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Log.e(TAG, "Handler: Error processing received message", e)
                    if (!isFinishing) Toast.makeText(this, "Error processing game data", Toast.LENGTH_SHORT).show()
                }
            }
            BluetoothConnectionService.MESSAGE_TOAST -> {
                val toastMsg = msg.data.getString(BluetoothConnectionService.TOAST) ?: "Unknown Message"
                Log.d(TAG,"Handler: MESSAGE_TOAST received: $toastMsg")
                if (!isFinishing && !isDestroyed) {
                    Toast.makeText(this@BluetoothGameActivity, toastMsg, Toast.LENGTH_SHORT).show()
                }
            }
        }
        true
    }

    // Helper function to get device MAC safely
    @SuppressLint("MissingPermission")
    private fun getMyDeviceAddress(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "getMyDeviceAddress: Missing BLUETOOTH_CONNECT permission on S+. Returning default.")
                return if (amIHost) "Host (NoPerm)" else "Client (NoPerm)"
            }
        }
        return try {
            BluetoothAdapter.getDefaultAdapter()?.address ?: (if (amIHost) "Host (NoAddr)" else "Client (NoAddr)")
        } catch (e: SecurityException) {
            Log.e(TAG, "getMyDeviceAddress: SecurityException getting MAC address.", e)
            if (amIHost) "Host (SecErr)" else "Client (SecErr)"
        }
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bluetooth_game)

        amIHost = intent.getBooleanExtra("IS_HOST", false)
        Log.i(TAG, "onCreate: Starting BluetoothGameActivity. Am I the Host? $amIHost")

        bluetoothService = BluetoothLobbyActivity.getBluetoothService()
        if (bluetoothService == null) {
            Log.e(TAG, "onCreate: Bluetooth service is NULL! Finishing activity.")
            Toast.makeText(this, "Connection service error", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        Log.d(TAG, "onCreate: Updating service handler to this activity.")
        bluetoothService?.updateHandler(handler)

        // Initialize UI
        statusTextView = findViewById(R.id.statusTextView)
        gameGrid = findViewById(R.id.gameGrid)
        backButton = findViewById(R.id.backButton)
        resetButton = findViewById(R.id.resetButton)
        exitDialog = findViewById(R.id.exitDialog)
        resetDialog = findViewById(R.id.resetDialog)
        dialogButtonYes = findViewById(R.id.dialogButtonYes)
        dialogButtonNo = findViewById(R.id.dialogButtonNo)
        resetDialogButtonYes = findViewById(R.id.resetDialogButtonYes)
        resetDialogButtonNo = findViewById(R.id.resetDialogButtonNo)

        endGameButtonsLayout = findViewById(R.id.endGameButtonsLayout)
        playAgainButton = findViewById(R.id.playAgainButton)
        backToHomeButton = findViewById(R.id.backToHomeButton)

        Log.d(TAG, "onCreate: UI elements initialized.")

        createBoard()
        setupListeners()
        disableBoard()
        gameEndedAndSaved = false

        // Initial setup based on Host/Client role
        if (amIHost) {
            statusTextView.text = "Connected. Choose first player..."
            isInitialChoicePending = true
            Log.d(TAG, "onCreate: Host - Scheduling choose player dialog.")
            Handler(Looper.getMainLooper()).postDelayed({
                if (isInitialChoicePending && !isFinishing && !isDestroyed) {
                    Log.d(TAG, "onCreate: Host - Showing choose player dialog now.")
                    showChoosePlayerDialog()
                } else {
                    Log.w(TAG, "onCreate: Host - Dialog skipped (not pending, finishing, or destroyed).")
                }
            }, 500)
        } else {
            Log.d(TAG, "onCreate: Client - Waiting for initial game state from Host.")
            statusTextView.text = "Connected. Waiting for Host..."
            val macAddress = getMyDeviceAddress()
            val initialClientMsg = createInitialBluetoothMessage()
            initialClientMsg.metadata.choices[1].name = macAddress

            Handler(Looper.getMainLooper()).postDelayed({
                val currentState = bluetoothService?.connectionState ?: BluetoothConnectionService.STATE_NONE
                if (currentState == BluetoothConnectionService.STATE_CONNECTED) {
                    Log.i(TAG, "onCreate: Client - Sending initial MAC info message after delay.")
                    bluetoothService?.sendGameMessage(initialClientMsg)
                } else {
                    Log.e(TAG, "onCreate: Client - Connection appears to have dropped before initial message could be sent. State: $currentState")
                    if (!isFinishing && !isDestroyed) {
                        statusTextView.text = "Connection Failed"
                        Toast.makeText(this, "Connection failed before starting.", Toast.LENGTH_SHORT).show()
                        disableBoard()
                    }
                }
            }, 700)
        }
    }

    private fun showChoosePlayerDialog(isReset: Boolean = false) {
        if (!amIHost || !isInitialChoicePending) {
            Log.w(TAG, "showChoosePlayerDialog called incorrectly (not host or not pending).")
            return
        }
        if (isFinishing || isDestroyed) {
            Log.w(TAG, "showChoosePlayerDialog called but activity is finishing/destroyed.")
            isInitialChoicePending = false
            return
        }

        Log.d(TAG, "showChoosePlayerDialog: Displaying dialog (isReset=$isReset).")
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Who Goes First?")
        builder.setMessage("Select who should take the first turn (as Player X).")
        builder.setCancelable(false)

        builder.setPositiveButton("I Go First (X)") { dialog, _ ->
            Log.i(TAG, "Host chose: I Go First (X)")
            isInitialChoicePending = false
            initializeAndSendGameState(hostGoesFirst = true, isReset = isReset)
            dialog.dismiss()
        }

        builder.setNegativeButton("Opponent Goes First (X)") { dialog, _ ->
            Log.i(TAG, "Host chose: Opponent Goes First (X)")
            isInitialChoicePending = false
            initializeAndSendGameState(hostGoesFirst = false, isReset = isReset)
            dialog.dismiss()
        }

        builder.setOnKeyListener { _, keyCode, event ->
            (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP)
        }

        try {
            builder.create().show()
        } catch (e: Exception) {
            Log.e(TAG, "Error showing choose player dialog", e)
            isInitialChoicePending = false
            Toast.makeText(this, "Error showing player choice dialog.", Toast.LENGTH_SHORT).show()
            initializeAndSendGameState(hostGoesFirst = true, isReset = isReset)
        }
    }

    @SuppressLint("MissingPermission")
    private fun initializeAndSendGameState(hostGoesFirst: Boolean, isReset: Boolean) {
        if (!amIHost) {
            Log.e(TAG, "initializeAndSendGameState called by Client? Aborting.")
            return
        }
        Log.d(TAG, "initializeAndSendGameState: hostGoesFirst=$hostGoesFirst, isReset=$isReset")
        val hostMac = getMyDeviceAddress()
        val clientMac = if (isReset && currentGameMessage != null) currentGameMessage?.metadata?.choices?.getOrNull(1)?.name else ""

        currentGameMessage = createInitialBluetoothMessage()
        currentGameMessage?.let { msg ->
            msg.gameState.connectionEstablished = true
            msg.gameState.firstPlayer = if (hostGoesFirst) "X" else "O"

            myPlayerChar = if (hostGoesFirst) "X" else "O"
            opponentPlayerChar = if (hostGoesFirst) "O" else "X"
            Log.d(TAG,"initializeAndSendGameState: Host is now '$myPlayerChar', Opponent is '$opponentPlayerChar'")

            msg.metadata.choices[0].name = hostMac
            msg.metadata.choices[1].name = clientMac ?: ""

            msg.gameState.reset = false
            gameEndedAndSaved = false

            Log.i(TAG, "Host ($myPlayerChar) sending initial/reset state. First player: ${msg.gameState.firstPlayer}, Client MAC known: ${clientMac?.isNotEmpty()}")
            sendGameMessage()
            isGameActive = true
            updateUIFromMessage(msg)
        } ?: Log.e(TAG, "initializeAndSendGameState: Failed to create initial message.")
    }


    // ### START OF UPDATED createBoard FUNCTION ###
    private fun createBoard() {
        gameGrid.removeAllViews()

        // Define the margin size (e.g., 2dp)
        val margin = (2 * resources.displayMetrics.density).toInt()

        for (i in 0..8) {
            val cell = Button(this).apply {
                // Use GridLayout.LayoutParams
                val params = GridLayout.LayoutParams()
                params.rowSpec = GridLayout.spec(i / 3, 1f) // row, weight 1
                params.columnSpec = GridLayout.spec(i % 3, 1f) // col, weight 1
                params.width = 0  // 0 width to respect weight
                params.height = 0 // 0 height to respect weight
                // Apply margin to all sides EXCEPT for edges touching the GridLayout border
                val topMargin = if (i / 3 == 0) margin else 0
                val leftMargin = if (i % 3 == 0) margin else 0
                params.setMargins(leftMargin, topMargin, margin, margin) // Apply margins

                layoutParams = params

                tag = i
                textSize = 40f
                setBackgroundColor(Color.WHITE) // Set background to white
                setOnClickListener { onCellClicked(this) }
                // Remove foreground ripple (optional)
                foreground = null
            }
            gameGrid.addView(cell)
        }
        Log.d(TAG, "createBoard: Board created with 9 cells.")
    }
    // ### END OF UPDATED createBoard FUNCTION ###


    private fun setupListeners() {
        backButton.setOnClickListener { handleBackButtonPress() }
        resetButton.setOnClickListener { handleResetButtonPress() }

        dialogButtonYes.setOnClickListener {
            Log.d(TAG, "Exit Dialog: Yes clicked.")
            sendDisconnectMessage()
            bluetoothService?.stop()
            finish()
        }
        dialogButtonNo.setOnClickListener {
            Log.d(TAG, "Exit Dialog: No clicked.")
            exitDialog.visibility = View.GONE
        }

        resetDialogButtonYes.setOnClickListener {
            Log.d(TAG, "Reset Dialog: Yes clicked.")
            sendResetRequest()
            resetDialog.visibility = View.GONE
        }
        resetDialogButtonNo.setOnClickListener {
            Log.d(TAG, "Reset Dialog: No clicked.")
            resetDialog.visibility = View.GONE
        }

        backToHomeButton.setOnClickListener {
            Log.d(TAG, "Back To Home button clicked.")
            sendDisconnectMessage()
            bluetoothService?.stop()
            finish()
        }

        playAgainButton.setOnClickListener {
            Log.d(TAG, "Play Again button clicked.")
            if (bluetoothService?.connectionState != BluetoothConnectionService.STATE_CONNECTED) {
                Log.w(TAG, "Play Again clicked, but connection is lost. Exiting.")
                bluetoothService?.stop()
                finish()
                return@setOnClickListener
            }
            handleResetButtonPress()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                Log.d(TAG, "onBackPressed: System back button pressed.")
                handleBackButtonPress()
            }
        })
    }

    private fun sendDisconnectMessage() {
        if (bluetoothService?.connectionState == BluetoothConnectionService.STATE_CONNECTED) {
            Log.d(TAG, "Sending disconnect notification.")
            try {
                val disconnectMsg = "{\"type\":\"disconnect\"}"
                bluetoothService?.write(disconnectMsg.toByteArray(Charsets.UTF_8))
            } catch (e: Exception) {
                Log.w(TAG, "Failed to send disconnect message.", e)
            }
        }
    }

    private fun handleBackButtonPress() {
        if (isGameActive && currentGameMessage != null) {
            exitDialog.visibility = View.VISIBLE
        } else {
            Log.d(TAG, "handleBackButtonPress: Game not active or not started, finishing.")
            bluetoothService?.stop()
            finish()
        }
    }

    private fun handleResetButtonPress() {
        if (currentGameMessage != null) {
            resetDialog.visibility = View.VISIBLE
        } else {
            Toast.makeText(this, "Game not started yet.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun onCellClicked(view: View) {
        val msg = currentGameMessage ?: run {
            Log.w(TAG, "onCellClicked: No current game message.")
            Toast.makeText(this, "Game not initialized.", Toast.LENGTH_SHORT).show()
            return
        }

        if (!::myPlayerChar.isInitialized || myPlayerChar.isEmpty()) {
            Log.w(TAG, "onCellClicked: Player characters not yet assigned. Ignoring click.")
            Toast.makeText(this, "Waiting for initial setup...", Toast.LENGTH_SHORT).show()
            return
        }

        if (!isGameActive || !isMyTurn(msg.gameState)) {
            Log.w(TAG, "Click ignored. Game Active: $isGameActive, Is My Turn: ${isMyTurn(msg.gameState)}")
            if (isGameActive && !isMyTurn(msg.gameState)) {
                Toast.makeText(this, "Opponent's turn ($opponentPlayerChar)", Toast.LENGTH_SHORT).show()
            } else if (!isGameActive) {
                Toast.makeText(this, "Game is over. Click 'Play Again'.", Toast.LENGTH_SHORT).show()
            }
            return
        }

        val cell = view as Button
        val tag = cell.tag as Int
        val row = tag / 3
        val col = tag % 3

        if (msg.gameState.board[row][col] == " ") {
            Log.i(TAG, "Cell ($row, $col) clicked by $myPlayerChar.")
            msg.gameState.board[row][col] = myPlayerChar
            msg.gameState.turn++
            cell.text = myPlayerChar
            cell.setTextColor(ContextCompat.getColor(this, if (myPlayerChar == "X") R.color.button_background else R.color.computer_o_color))
            cell.isClickable = false

            val (loser, _) = GameLogic.checkWinnerBluetooth(msg.gameState.board)
            if (loser.isNotEmpty()) {
                Log.i(TAG,"Game Over: Player $loser lost.")
                msg.gameState.winner = loser
                endGame(winnerChar = if (loser == myPlayerChar) opponentPlayerChar else myPlayerChar)
            } else if (isBoardFull(msg.gameState.board)) {
                Log.i(TAG,"Game Over: Draw.")
                msg.gameState.draw = true
                endGame(winnerChar = "Draw")
            } else {
                statusTextView.text = "Opponent's Turn ($opponentPlayerChar)"
                sendGameMessage()
            }
        } else {
            Log.w(TAG, "Cell ($row, $col) already occupied. Ignoring click.")
            Toast.makeText(this, "Cell already taken.", Toast.LENGTH_SHORT).show()
        }
    }


    private fun endGame(winnerChar: String) {
        if (gameEndedAndSaved) return

        isGameActive = false
        disableBoard()

        val resultText: String = when (winnerChar) {
            "Draw" -> {
                statusTextView.text = "It's a Tie!"
                "Draw"
            }
            myPlayerChar -> {
                statusTextView.text = "You Win!"
                "You"
            }
            else -> {
                statusTextView.text = "You Lose!"
                "Opponent"
            }
        }

        endGameButtonsLayout.visibility = View.VISIBLE
        resetButton.visibility = View.GONE

        saveGameRecord(resultText)
        gameEndedAndSaved = true

        currentGameMessage?.let {
            if (winnerChar == "Draw") it.gameState.draw = true
            else it.gameState.winner = if (resultText == "You") opponentPlayerChar else myPlayerChar
            sendGameMessage()
        }
    }


    private fun handleReceivedMessage(msg: GameMessage) {
        Log.i(TAG, "handleReceivedMessage: Received Turn=${msg.gameState.turn}, FirstPlayer='${msg.gameState.firstPlayer}', Reset=${msg.gameState.reset}")

        if (currentGameMessage == null && !amIHost) {
            if (msg.gameState.firstPlayer.isNullOrEmpty() || (msg.gameState.firstPlayer != "X" && msg.gameState.firstPlayer != "O")) {
                Log.w(TAG, "Client received message but 'firstPlayer' is not set. Waiting for proper initial state.")
                return
            }
            Log.i(TAG, "Client received INITIAL game state from host. First player: ${msg.gameState.firstPlayer}")
            currentGameMessage = msg
            myPlayerChar = if (msg.gameState.firstPlayer == "X") "O" else "X"
            opponentPlayerChar = msg.gameState.firstPlayer
            Log.i(TAG, "Client assigned role: $myPlayerChar.")
            isGameActive = true
            gameEndedAndSaved = false
            updateUIFromMessage(msg)
            if (!isFinishing) Toast.makeText(this, "Game started. You are '$myPlayerChar'.", Toast.LENGTH_SHORT).show()
            return
        }


        val current = currentGameMessage ?: run {
            Log.e(TAG, "handleReceivedMessage: currentGameMessage is null unexpectedly (Host: $amIHost)! Ignoring message.")
            return
        }

        if (amIHost && msg.gameState.reset && !current.gameState.reset) {
            Log.i(TAG, "Host received reset request from Client.")
            current.gameState.reset = true
            resetGame()
            return
        }

        if (msg.gameState.turn == 0 && (current.gameState.turn > 0 || current.gameState.winner.isNotEmpty() || current.gameState.draw)) {
            Log.i(TAG, "Client received new game state (Turn 0). Processing as reset.")
            currentGameMessage = msg
            myPlayerChar = if (msg.gameState.firstPlayer == "X") "O" else "X"
            opponentPlayerChar = msg.gameState.firstPlayer
            Log.d(TAG, "Client roles reassigned: $myPlayerChar. First player: ${msg.gameState.firstPlayer}")
            isGameActive = true
            gameEndedAndSaved = false
            updateUIFromMessage(msg)
            if (!isFinishing) Toast.makeText(this, "New game started. You are '$myPlayerChar'.", Toast.LENGTH_SHORT).show()
            return
        }

        if (msg.gameState.reset && current.gameState.reset) {
            Log.d(TAG, "Ignoring received reset message as reset is already in progress locally.")
            return
        }

        if (msg.gameState.turn >= current.gameState.turn) {
            Log.d(TAG, "Applying received game state update. Turn: ${msg.gameState.turn}")

            if (msg.gameState.winner.isEmpty() && !msg.gameState.draw) {
                msg.gameState.firstPlayer = current.gameState.firstPlayer
                msg.metadata = current.metadata
                msg.gameState.reset = false
            }

            currentGameMessage = msg
            val wasGameActive = isGameActive
            isGameActive = msg.gameState.winner.isEmpty() && !msg.gameState.draw

            updateUIFromMessage(msg)

            if (wasGameActive && !isGameActive && !gameEndedAndSaved) {
                Log.d(TAG, "Game ended due to received message. Determining winner...")
                val resultText = when {
                    msg.gameState.draw -> "Draw"
                    msg.gameState.winner == myPlayerChar -> "Opponent"
                    msg.gameState.winner == opponentPlayerChar -> "You"
                    else -> "Unknown"
                }
                saveGameRecord(resultText)
                gameEndedAndSaved = true
            }

            return
        }

        Log.w(TAG, "Ignoring received message: Turn (${msg.gameState.turn}) is not newer than current (${current.gameState.turn}).")
    }


    private fun updateUIFromMessage(msg: GameMessage) {
        if (!::myPlayerChar.isInitialized || myPlayerChar.isEmpty()) {
            Log.w(TAG, "updateUIFromMessage called before player characters assigned.")
            statusTextView.text = if (amIHost && isInitialChoicePending) "Choose first player..." else "Waiting for Host..."
            disableBoard()
            return
        }

        val state = msg.gameState
        Log.d(TAG, "updateUIFromMessage: Updating board and status. Current Turn=${state.turn}, My Turn=${isMyTurn(state)}, Active=$isGameActive, Winner='${state.winner}', Draw=${state.draw}")

        // 1. Update Board & Clickability
        var boardChanged = false
        for (i in 0..8) {
            val row = i / 3
            val col = i % 3
            val cell = gameGrid.findViewWithTag<Button>(i) ?: continue
            val newStateChar = state.board[row][col]
            val currentText = cell.text.toString()
            val expectedText = if (newStateChar == " ") "" else newStateChar

            if (currentText != expectedText) {
                boardChanged = true
                cell.text = expectedText
                when (newStateChar) {
                    "X" -> cell.setTextColor(ContextCompat.getColor(this, R.color.button_background))
                    "O" -> cell.setTextColor(ContextCompat.getColor(this, R.color.computer_o_color))
                    else -> cell.setTextColor(ContextCompat.getColor(this, R.color.game_text_and_icons))
                }
            }
            cell.isClickable = isGameActive && isMyTurn(state) && newStateChar == " "
        }
        if (boardChanged) Log.d(TAG, "updateUIFromMessage: Board UI update completed.")

        // 2. Update Status Text
        val newStatus: String = when {
            state.winner.isNotEmpty() -> if (state.winner == myPlayerChar) "You Lose!" else "You Win!"
            state.draw -> "It's a Tie!"
            isGameActive -> if (isMyTurn(state)) "Your Turn ($myPlayerChar)" else "Opponent's Turn ($opponentPlayerChar)"
            else -> "Waiting..."
        }

        if (statusTextView.text != newStatus) {
            statusTextView.text = newStatus
            Log.d(TAG, "updateUIFromMessage: Status text updated to: $newStatus")
        }

        // 3. Show/Hide End Game Buttons
        if (!isGameActive && (state.winner.isNotEmpty() || state.draw)) {
            endGameButtonsLayout.visibility = View.VISIBLE
            resetButton.visibility = View.GONE
            if (bluetoothService?.connectionState != BluetoothConnectionService.STATE_CONNECTED) {
                playAgainButton.text = "New Game (Exit)"
            } else {
                playAgainButton.text = "Play Again"
            }
        } else {
            endGameButtonsLayout.visibility = View.GONE
            resetButton.visibility = View.VISIBLE
        }
    }


    private fun sendGameMessage() {
        val messageToSend = currentGameMessage?.copy(
            gameState = currentGameMessage!!.gameState.copy(),
            metadata = currentGameMessage!!.metadata.copy(choices = currentGameMessage!!.metadata.choices.map { it.copy() })
        )

        if (messageToSend != null) {
            Log.i(TAG, "sendGameMessage: Sending Turn=${messageToSend.gameState.turn}, Reset=${messageToSend.gameState.reset}, FirstPlayer=${messageToSend.gameState.firstPlayer}, Winner='${messageToSend.gameState.winner}', Draw=${messageToSend.gameState.draw}")
            bluetoothService?.sendGameMessage(messageToSend)
        } else {
            Log.e(TAG, "sendGameMessage called but currentGameMessage is null!")
        }
    }


    private fun sendResetRequest() {
        val current = currentGameMessage

        if (!isGameActive && current != null && (current.gameState.winner.isNotEmpty() || current.gameState.draw) && !amIHost) {
            Toast.makeText(this, "Only the Host can start a new game.", Toast.LENGTH_SHORT).show()
            Log.w(TAG, "sendResetRequest: Client tried to reset a finished game.")
            return
        }

        if (amIHost) {
            Log.i(TAG, "Host initiated reset. Showing dialog.")
            isInitialChoicePending = true
            statusTextView.text = "Choose first player for new game..."
            disableBoard()
            if (!isFinishing && !isDestroyed) showChoosePlayerDialog(isReset = true)
        }
        else if (current != null) {
            Log.i(TAG, "Client sending reset request.")
            val resetMsg = current.copy(
                gameState = current.gameState.copy(reset = true)
            )
            bluetoothService?.sendGameMessage(resetMsg)
            statusTextView.text = "Reset request sent. Waiting..."
            if (isGameActive) {
                isGameActive = false
                disableBoard()
            }
        } else {
            Log.w(TAG, "sendResetRequest: Unhandled case (isGameActive=$isGameActive, amIHost=$amIHost, current=$current)")
            Toast.makeText(this, "Cannot reset at this time.", Toast.LENGTH_SHORT).show()
        }
    }


    private fun resetGame() {
        Log.i(TAG, "Resetting game locally (due to received msg or Host choice).")

        if (amIHost) {
            if (!isInitialChoicePending) {
                Log.i(TAG, "Host received reset request. Showing dialog.")
                isInitialChoicePending = true
                statusTextView.text = "Opponent requested reset. Choose first player..."
                disableBoard()
                if (!isFinishing && !isDestroyed) showChoosePlayerDialog(isReset = true)
            } else {
                Log.d(TAG, "Host resetGame called, but initial choice is already pending.")
            }
        } else {
            Log.i(TAG, "Client resetting UI, waiting for Host's new game state.")
            currentGameMessage = null
            if (::myPlayerChar.isInitialized) myPlayerChar = ""
            if (::opponentPlayerChar.isInitialized) opponentPlayerChar = ""

            statusTextView.text = "Game reset. Waiting for Host..."
            for (i in 0..8) {
                val cell = gameGrid.findViewWithTag<Button>(i)
                cell?.text = ""
                cell?.setBackgroundColor(Color.WHITE) // Ensure background is reset
            }
            disableBoard()
            endGameButtonsLayout.visibility = View.GONE
            resetButton.visibility = View.VISIBLE
            gameEndedAndSaved = false
        }
    }


    private fun isMyTurn(state: GameState): Boolean {
        if (!::myPlayerChar.isInitialized || myPlayerChar.isEmpty() || state.firstPlayer.isNullOrEmpty()) {
            return false
        }
        val isXTurn = state.turn % 2 == 0
        return (isXTurn && myPlayerChar == "X") || (!isXTurn && myPlayerChar == "O")
    }

    private fun isBoardFull(board: Array<Array<String>>): Boolean {
        return board.all { row -> row.all { cell -> cell != " " } }
    }

    private fun disableBoard() {
        Log.d(TAG, "Disabling board interaction.")
        for (i in 0..8) {
            val cell = gameGrid.findViewWithTag<Button>(i)
            cell?.isClickable = false
        }
    }

    private fun saveGameRecord(winnerResult: String) {
        val sdf = SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a", Locale.getDefault())
        val timestamp = sdf.format(Date())

        val record = GameRecord(
            timestamp = timestamp,
            winner = winnerResult,
            difficulty = "N/A",
            opponent = "Friend (Bluetooth)"
        )

        val records = loadGameRecords().toMutableList()
        records.add(0, record)

        try {
            val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
            val editor = sharedPrefs.edit()
            val gson = Gson()
            val json = gson.toJson(records)
            editor.putString("GAME_HISTORY", json)
            editor.apply()
            Log.i(TAG, "Game record saved successfully: Winner=$winnerResult")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving game record", e)
            Toast.makeText(this, "Error saving game history", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadGameRecords(): List<GameRecord> {
        return try {
            val sharedPrefs = getSharedPreferences("GamePrefs", Context.MODE_PRIVATE)
            val gson = Gson()
            val json = sharedPrefs.getString("GAME_HISTORY", null)
            val type = object : TypeToken<List<GameRecord>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (e: Exception) {
            Log.e(TAG, "Error loading game records", e)
            Toast.makeText(this, "Error loading game history", Toast.LENGTH_SHORT).show()
            emptyList()
        }
    }


    override fun onDestroy() {
        super.onDestroy()
        Log.i(TAG, "onDestroy: BluetoothGameActivity is being destroyed. isFinishing=$isFinishing")
        if (bluetoothService?.getHandler() == this.handler) {
            Log.d(TAG, "onDestroy: Clearing service handler.")
            bluetoothService?.updateHandler(null)
        }
        if (isFinishing) {
            Log.i(TAG, "onDestroy: Activity is finishing, stopping Bluetooth service.")
            sendDisconnectMessage()
            bluetoothService?.stop()
        } else {
            Log.d(TAG, "onDestroy: Activity not finishing (config change?), service persists.")
        }
    }
}