package com.example.meseretictactoe

// A simple data class to hold all the information for one game record.
data class GameRecord(
    val timestamp: String,
    val winner: String,
    val difficulty: String,
    val opponent: String
)