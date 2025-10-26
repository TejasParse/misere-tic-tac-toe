# Misere Tic-Tac-Toe for Android

## Project Description

**Misere Tic-Tac-Toe** is an Android application written in Kotlin, It is the "losing" version of the Tic-Tac-Toe game. In this version, the objective is the opposite: **the player who forms a line of three of their symbols (X or O) *loses* the game.** If the board gets filled up with no player forming a line, the result is a draw.

This application has three game modes:

1.  **Play vs. Computer:** Play against a computer opponent (AI) with adjustable difficulty levels:
    * **Easy:** The computer opponent (AI) makes random moves.
    * **Medium:** The computer opponent (AI) makes optimal moves 50% of the time and random moves 50% of the time.
    * **Hard:** The computer opponent (AI) uses the Minimax algorithm with alpha-beta pruning and is unbeatable.
2.  **Play with a Friend (On-Device):** Two players can play with each other on the same device.
3.  **Play with a Friend (Two-Device):** Two players can play on two devices connected directly using Bluetooth peer-to-peer communication.

### Key Features:

* **Misere Gameplay Logic:** The "losing" condition is implemented.
* **Minimax AI:** Provides a decent AI opponent for single-player.
* **Bluetooth P2P:** Allows direct device-to-device multiplayer gameplay without the involvement of a central server. Game state synchronization is done with JSON objects.
* **Settings:** Provides an option to adjust the AI difficulty level. The difficulty level can be changed while playing a game against the computer.
* **Game History:** Automatically records the outcome (winner/draw), opponent type, difficulty level, and timestamp of each completed game.
* **Persistence:** Uses `SharedPreferences` to store the AI difficulty level and game history so that the data persists even after the app is closed.

---
## Usage Instructions

### 1. Starting the App

Launch the application. The home page will display the game title, a Tic-Tac-Toe board, and play, settings and history buttons.
* **History Button (Clock Icon):** To display past game results.".
* **Gear Icon (Settings Button):** To set the difficulty for the "Play with Computer" mode.

### 2. Playing vs. Computer


1.  **Set Difficulty (Optional):** Go to **Settings** (Gear Icon) on the home page and click Easy, Medium, or Hard and then click **Save**. The home page displays the selected difficulty.
2.  Click the **"Play with Computer"** button on the home page.
3.  The game board is displayed. The level of difficulty is indicated at the top-left. Player X (You) goes first.
4.  Click on any vacant box to place your 'X'.
5.  The computer ('O') will wait for a second and then make its move.
6.  Play switches back and forth until a player loses (gets a line : vertical, horizontal, diagonal) or the game ends in a draw.
7.  **Changing Difficulty Mid-Game:**
* Click the **Settings Button (Gear Icon)** on the game board (top-right).
    * Click a new difficulty level on the Settings page and click **Save**.
    * You'll be returned to the game. A "Changing difficulty." loader will be displayed.
* The game will continue with the *new* difficulty for the rest of the game. The difficulty level displayed at the top-left will change.
8.  **Reset/Back:**
* Press the **Reset Button (Circular Arrow Icon)** to restart the current game.
* Press the **Back Button (Arrow Icon)** to exit the game (a confirmation dialog is displayed if the game has not finished yet).
9.  Press **"Play Again)"** to reset the board or **"Back to Home Screen)"** to return to the main menu when the game is finished.

### 3. Playing with a Friend (On-Device)


1.  Click the **"Play with a Friend"** button on the home page.
2.  A dialog box is displayed. Click **"On Device Play"**.
3.  The game board is displayed. Player X goes first.
4.  Players take turns clicking empty squares on the same device.
5.  The game concludes when a player loses or it is a draw.
6.  **Reset/Back:**
* Click the **Reset Button** to play again.
    * Click the **Back Button** to exit (with prompt).
7.  When the game is over, click **"Play Again"** or **"Back to Home Screen"**.

### 4. Playing with a Friend (Two-Device via Bluetooth)

**Setup:**

* **Turn on Bluetooth:** Make sure Bluetooth is turned on in *both* devices.
* **Pair Devices:** You *must* pair the two devices through the Android system Bluetooth settings before running the game in the app.
**Starting the Game:**

1.  On *both* devices, launch the Misere Tic-Tac-Toe app.
2.  On *both* devices, tap **"Play with a Friend"**.
3.  On *both* devices, tap **"Two Device Play"**.
4.  The Bluetooth Lobby screen appears.
* The app will request necessary Bluetooth permissions if not already granted.
    * It will prompt you to enable Bluetooth if it is turned off.
* The status will at first read "Listening for connections."
5.  **Identify Host & Client:** Identify which player is going to be the "Host" (the one that waits for the connection) and which is going to be the "Client" (the one that initiates the connection).
6.  **Host Actions:** The Host player simply waits on the Bluetooth Lobby screen. Their status should say "Listening.".
7.  **Client Actions:**
* The Client player looks at the **"Tap Paired Device to Connect:"** list.
* If the Host's device is not immediately visible, tap the **Refresh Button (Circular Arrow Icon)** next to the label.
    * Once the Host's device name appears, the Client taps on it.
    * The status should now say "Connecting.".
8.  **Connection:** Both devices will automatically enter the Bluetooth game screen once connected.

**Gameplay:**

1.  **"Who Goes First?":** The **Host** device shows a dialog: "Who Goes First?". The Host taps either **"I Go First (X)"** or **"Opponent Goes First (X)"**.
2.  The game starts immediately. The Client device automatically gets the other symbol. The status text indicates whose turn it is.
3.  Players take turns tapping empty squares on their own screen. The move is instantly shown on both screens.
4.  Tapping is disabled when it is not your turn.
5.  The game continues until one player loses or it is a draw. The result is shown on both screens.
6.  **Reset/Back:**
*   Either player can tap the **Reset Button**. A request is sent to the Host. The "Who Goes First?" dialog is shown on the Host to start the new round. The Client waits for the response from the Host.
* Either player can press the **Back Button**. A confirmation dialog box appears. If accepted, connection is lost, and the player is returned to the main menu. The other player gets a "Connection lost" message.
7.  When the game ends, press **"Play Again"** or **"Back to Home Screen"**.

---