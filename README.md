# Misere Tic-Tac-Toe (Android)

## Project Description

This is an Android application for **Misere Tic-Tac-Toe**,the opposite of the classic Tic-Tac-Toe game. In this version, the goal is to avoid getting three of your marks ('X' or 'O') in a row (horizontally, vertically, or diagonally). The first player to make a line of three *loses*.

The app is built natively in **Kotlin** and provides a clean interface for playing the game in various modes.

---

## Features

* **Game Modes:**
    * **Play with Computer:** Challenge an AI opponent with three difficulty levels (Easy, Medium, Hard). The AI uses the Minimax algorithm with alpha-beta pruning.
    * **Play with a Friend (On Device):** Two players can share the same device and take turns.
    * **Play with a Friend (Two Device):** Play against another person on a separate device using a **Bluetooth** peer-to-peer connection.
* **Settings:** Adjust the difficulty level for the computer opponent. Changes are saved persistently.
* **Game History:** Review the results of past games, including the winner, opponent type, difficulty (if applicable), and timestamp.

---

## Usage Instructions

### Prerequisites

* Android Studio ([Download here](https://developer.android.com/studio))
* An Android device or emulator (API level 24 or higher recommended)
* For two-device play: Two Android devices with Bluetooth enabled.

### Building and Running

1.  **Clone the Repository:**
    ```bash
    git clone https://github.com/Vedang1308/CSE-535-F25-Project-2.git
    cd Misere-Tic-Tac-Toe
    ```
2.  **Open in Android Studio:**
    * Launch Android Studio.
    * Select "Open" or "Open an Existing Project".
    * Navigate to the cloned `Misere-Tic-Tac-Toe` directory and select it.
3.  **Run the App:**
    * Connect an Android device via USB (ensure USB debugging is enabled) or start an Android Virtual Device (AVD) from the AVD Manager.
    * Select your target device from the dropdown menu in the toolbar.
    * Click the "Run 'app'" button.

### How to Play

1.  **Main Menu (`MainActivity`):**
    * The app opens to the main menu.
    * You'll see options to "Play with Computer" and "Play with a Friend".
    * Use the **Settings** icon in the top right to change the AI difficulty.
    * Use the **History** icon to view past game records.
2.  **Playing vs. Computer (`GameActivity`):**
    * Tap "Play with Computer".
    * The game board appears. Tap an empty cell to place your 'X'.
    * The computer ('O') will take its turn automatically after a short delay.
    * Remember: Try to *force* the computer to make a line of three 'O's!
    * Use the back arrow (←) to exit (confirms first) or the reset icon to restart the current game.
3.  **Playing vs. Friend (On Device) (`GameActivity`):**
    * Tap "Play with a Friend".
    * A dialog appears; select "On Device Play".
    * Player X starts. Tap an empty cell.
    * Pass the device to Player O to take their turn.
    * Continue alternating turns.
4.  **Playing vs. Friend (Two Device - Bluetooth):**
    * Tap "Play with a Friend".
    * Select "Two Device Play".
    * This opens the Bluetooth connection screen (`BluetoothConnectActivity`).
    * **Permissions:** Grant Bluetooth and Location (if required on older Android versions) permissions when prompted. Ensure Bluetooth and Location (if needed) are turned on in device settings.
    * **Hosting:** One player taps "Host". Their device becomes discoverable and waits for a connection.
    * **Connecting:** The other player taps "Connect to Host". The app scans for nearby Bluetooth devices. Paired devices appear first, followed by newly discovered ones. Tap the Host player's device name in the list to initiate the connection.
    * **Starting Game:** Once connected, both players will see a dialog asking "Who goes first?". Choose "Me" or "Opponent". This determines who plays as 'X' (goes first).
    * The game starts (`GameActivityRemote`). Take turns tapping empty cells. The game state is synchronized automatically over Bluetooth.
    * Use the reset icon to request a new game from the opponent. The opponent must accept the request.

---