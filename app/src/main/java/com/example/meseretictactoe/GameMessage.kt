package com.example.meseretictactoe

// Using mutable lists (Array<Array<String>>) to match the JSON.
data class GameMessage(
    var gameState: GameState,
    var metadata: MetaData
)

data class GameState(
    var board: Array<Array<String>>,
    var turn: Int, // Changed to Int for easier incrementing
    var winner: String, // Keep as String (" " or player ID/MAC or "X" / "O")
    var draw: Boolean,
    var connectionEstablished: Boolean,
    var reset: Boolean,
    var firstPlayer: String = "" // ### THIS FIELD IS NEEDED ###
) {
    // Need contentDeepEquals for comparing Array<Array<String>>
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as GameState
        if (!board.contentDeepEquals(other.board)) return false
        if (turn != other.turn) return false
        if (winner != other.winner) return false
        if (draw != other.draw) return false
        if (connectionEstablished != other.connectionEstablished) return false
        if (reset != other.reset) return false
        if (firstPlayer != other.firstPlayer) return false // ### Check the new field ###
        return true
    }
    override fun hashCode(): Int {
        var result = board.contentDeepHashCode()
        result = 31 * result + turn
        result = 31 * result + winner.hashCode()
        result = 31 * result + draw.hashCode()
        result = 31 * result + connectionEstablished.hashCode()
        result = 31 * result + reset.hashCode()
        result = 31 * result + firstPlayer.hashCode() // ### Include the new field ###
        return result
    }
}

// MetaData, PlayerChoice, MiniGame remain the same
data class MetaData(
    var choices: List<PlayerChoice>,
    var miniGame: MiniGame
)

data class PlayerChoice(
    val id: String, // "player1" or "player2"
    var name: String // Device MAC Address or Name
)

data class MiniGame(
    var player1Choice: String, // Will store MAC Address of who chose first
    var player2Choice: String // Keep as per spec, might be useful later
)


// Updated helper function
fun createInitialBluetoothMessage(): GameMessage {
    val board = arrayOf(
        arrayOf(" ", " ", " "),
        arrayOf(" ", " ", " "),
        arrayOf(" ", " ", " ")
    )
    val gameState = GameState(
        board = board,
        turn = 0,
        winner = "",
        draw = false,
        connectionEstablished = false,
        reset = false,
        firstPlayer = "" // Initialize as empty
    )
    val metadata = MetaData(
        choices = listOf(PlayerChoice("player1", ""), PlayerChoice("player2", "")),
        miniGame = MiniGame(player1Choice = "", player2Choice = "")
    )
    return GameMessage(gameState, metadata)
}