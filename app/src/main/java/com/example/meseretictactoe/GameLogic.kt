package com.example.meseretictactoe

import kotlin.random.Random

object GameLogic {

    const val PLAYER_X = 'X'
    const val PLAYER_O = 'O'
    private const val EMPTY_CELL = ' '

    fun getComputerMove(board: Array<Char>, difficulty: String): Int {
        return when (difficulty) {
            "Easy" -> getRandomMove(board)
            "Hard" -> findBestMove(board)
            "Medium" -> if (Random.nextBoolean()) findBestMove(board) else getRandomMove(board)
            else -> getRandomMove(board)
        }
    }
    fun checkWinner(board: Array<Char>): String {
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

            if (line == "XXX") return "O_WINS" // Misere Logic: X completes line, O wins
            if (line == "OOO") return "X_WINS" // Misere Logic: O completes line, X wins
        }

        if (board.contains(EMPTY_CELL)) {
            return "IN_PROGRESS"
        }

        return "DRAW"
    }

    // ### NEW FUNCTION ###
    /**
     * Checks for a winner on a 2D String array (for Bluetooth game).
     * Returns a Pair: <Loser Char, Winning Line Indices>
     * Misere Logic: The player who makes a line *loses*.
     */
    fun checkWinnerBluetooth(board: Array<Array<String>>): Pair<String, List<Int>> {
        val lines = listOf(
            // Rows
            listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
            // Cols
            listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
            // Diagonals
            listOf(0, 4, 8), listOf(2, 4, 6)
        )

        for (line in lines) {
            val (a, b, c) = line
            val (rowA, colA) = a / 3 to a % 3
            val (rowB, colB) = b / 3 to b % 3
            val (rowC, colC) = c / 3 to c % 3

            val charA = board[rowA][colA]
            if (charA == " ") continue

            if (charA == board[rowB][colB] && charA == board[rowC][colC]) {
                // We found a line. The player who made it (charA) is the *loser*.
                return Pair(charA, line)
            }
        }

        // No winner yet
        return Pair("", emptyList())
    }
    // ### END OF NEW FUNCTION ###


    private fun getRandomMove(board: Array<Char>): Int {
        val availableMoves = board.indices.filter { board[it] == EMPTY_CELL }
        return availableMoves.random()
    }

    private fun findBestMove(board: Array<Char>): Int {
        var bestVal = Int.MIN_VALUE
        var bestMove = -1

        for (i in board.indices) {
            if (board[i] == EMPTY_CELL) {
                board[i] = PLAYER_O
                val moveVal = minimax(board, 0, false, Int.MIN_VALUE, Int.MAX_VALUE)
                board[i] = EMPTY_CELL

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

        if (score == 10) return score - depth
        if (score == -10) return score + depth
        if (!board.contains(EMPTY_CELL)) return 0

        var currentAlpha = alpha
        var currentBeta = beta

        if (isMax) {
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
        } else {
            var best = Int.MAX_VALUE
            for (i in board.indices) {
                if (board[i] == EMPTY_CELL) {
                    board[i] = PLAYER_X
                    best = minOf(best, minimax(board, depth + 1, !isMax, currentAlpha, currentBeta))
                    board[i] = EMPTY_CELL
                    currentBeta = minOf(currentBeta, best)
                    if (currentBeta <= currentAlpha) break
                }
            }
            return best
        }
    }

    private fun evaluate(board: Array<Char>): Int {
        // Misere logic:
        // "OOO" is a win for X (score -10)
        // "XXX" is a win for O (score +10)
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
            if (line == "OOO") return -10 // O loses, so this is bad for O (minimizer)
            if (line == "XXX") return 10  // X loses, so this is good for O (maximizer)
        }
        return 0
    }
}