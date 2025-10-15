package com.example.meseretictactoe

import kotlin.random.Random

object GameLogic {

    const val PLAYER_X = 'X'
    const val PLAYER_O = 'O'
    private const val EMPTY_CELL = ' '

    // --- Public Functions ---

    fun getComputerMove(board: Array<Char>, difficulty: String): Int {
        return when (difficulty) {
            "Easy" -> getRandomMove(board)
            "Hard" -> findBestMove(board)
            "Medium" -> if (Random.nextBoolean()) findBestMove(board) else getRandomMove(board)
            else -> getRandomMove(board)
        }
    }

    /**
     * Checks the state of the game.
     * REMEMBER: The player who makes a line of 3 LOSES.
     */
    fun checkWinner(board: Array<Char>): String {
        // Check all 8 winning lines
        for (i in 0..7) {
            val line = when (i) {
                0 -> "${board[0]}${board[1]}${board[2]}"
                1 -> "${board[3]}${board[4]}${board[5]}"
                2 -> "${board[6]}${board[7]}${board[8]}"
                3 -> "${board[0]}${board[3]}${board[6]}"
                4 -> "${board[1]}${board[4]}${board[7]}"
                5 -> "${board[2]}${board[5]}${board[8]}"
                6 -> "${board[0]}${board[4]}${board[8]}"
                7 -> "${board[2]}${board[4]}${board[6]}"
                else -> ""
            }

            // Misère Rule: If a player completes a line, the OTHER player wins.
            if (line == "XXX") return "O_WINS" // Player X made a line, so O wins
            if (line == "OOO") return "X_WINS" // Player O made a line, so X wins
        }

        if (board.contains(EMPTY_CELL)) {
            return "IN_PROGRESS"
        }

        return "DRAW"
    }


    // --- AI Logic (Minimax with Alpha-Beta Pruning) ---

    private fun getRandomMove(board: Array<Char>): Int {
        val availableMoves = board.indices.filter { board[it] == EMPTY_CELL }
        return availableMoves.random()
    }

    private fun findBestMove(board: Array<Char>): Int {
        var bestVal = Int.MIN_VALUE
        var bestMove = -1

        for (i in board.indices) {
            if (board[i] == EMPTY_CELL) {
                board[i] = PLAYER_O // Make the move
                val moveVal = minimax(board, 0, false, Int.MIN_VALUE, Int.MAX_VALUE)
                board[i] = EMPTY_CELL // Undo the move

                if (moveVal > bestVal) {
                    bestMove = i
                    bestVal = moveVal
                }
            }
        }
        return bestMove
    }

    private fun minimax(board: Array<Char>, depth: Int, isMax: Boolean, alpha: Int, beta: Int): Int {
        val score = evaluate(board)

        if (score == 10) return score - depth // Computer (O) loses
        if (score == -10) return score + depth // Player (X) loses
        if (!board.contains(EMPTY_CELL)) return 0 // Draw

        var currentAlpha = alpha
        var currentBeta = beta

        if (isMax) { // Maximizer's move (Computer 'O')
            var best = Int.MIN_VALUE
            for (i in board.indices) {
                if (board[i] == EMPTY_CELL) {
                    board[i] = PLAYER_O
                    best = maxOf(best, minimax(board, depth + 1, !isMax, currentAlpha, currentBeta))
                    board[i] = EMPTY_CELL
                    currentAlpha = maxOf(currentAlpha, best)
                    if (currentBeta <= currentAlpha) break // Pruning
                }
            }
            return best
        } else { // Minimizer's move (Player 'X')
            var best = Int.MAX_VALUE
            for (i in board.indices) {
                if (board[i] == EMPTY_CELL) {
                    board[i] = PLAYER_X
                    best = minOf(best, minimax(board, depth + 1, !isMax, currentAlpha, currentBeta))
                    board[i] = EMPTY_CELL
                    currentBeta = minOf(currentBeta, best)
                    if (currentBeta <= currentAlpha) break // Pruning
                }
            }
            return best
        }
    }

    private fun evaluate(board: Array<Char>): Int {
        // Same logic as checkWinner but returns scores
        for (i in 0..7) {
            val line = when (i) {
                0 -> "${board[0]}${board[1]}${board[2]}"
                1 -> "${board[3]}${board[4]}${board[5]}"
                2 -> "${board[6]}${board[7]}${board[8]}"
                3 -> "${board[0]}${board[3]}${board[6]}"
                4 -> "${board[1]}${board[4]}${board[7]}"
                5 -> "${board[2]}${board[5]}${board[8]}"
                6 -> "${board[0]}${board[4]}${board[8]}"
                7 -> "${board[2]}${board[4]}${board[6]}"
                else -> ""
            }
            // Misère Rule Scoring:
            // If computer (O) makes a line, it's a loss for computer. Return a bad score.
            if (line == "OOO") return -10
            // If player (X) makes a line, it's a win for computer. Return a good score.
            if (line == "XXX") return 10
        }
        return 0 // No winner yet
    }
}