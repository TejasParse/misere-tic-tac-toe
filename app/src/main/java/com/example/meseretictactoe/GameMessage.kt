package com.example.meseretictactoe
data class GameMessage(
    var gameState: GameState,
    var metadata: MetaData
)

data class GameState(
    var board: Array<Array<String>>,
    var turn: Int,
    var winner: String,
    var draw: Boolean,
    var connectionEstablished: Boolean,
    var reset: Boolean,
    var firstPlayer: String = ""
) {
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
        if (firstPlayer != other.firstPlayer) return false
        return true
    }
    override fun hashCode(): Int {
        var result = board.contentDeepHashCode()
        result = 31 * result + turn
        result = 31 * result + winner.hashCode()
        result = 31 * result + draw.hashCode()
        result = 31 * result + connectionEstablished.hashCode()
        result = 31 * result + reset.hashCode()
        result = 31 * result + firstPlayer.hashCode()
        return result
    }
}

data class MetaData(
    var choices: List<PlayerChoice>,
    var miniGame: MiniGame
)

data class PlayerChoice(
    val id: String,
    var name: String
)

data class MiniGame(
    var player1Choice: String,
    var player2Choice: String
)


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
        firstPlayer = ""
    )
    val metadata = MetaData(
        choices = listOf(PlayerChoice("player1", ""), PlayerChoice("player2", "")),
        miniGame = MiniGame(player1Choice = "", player2Choice = "")
    )
    return GameMessage(gameState, metadata)
}