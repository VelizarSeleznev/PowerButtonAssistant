# PowerButtonAssistant

PowerButtonAssistant is an Android application that provides a floating avatar and voice/speech assistant overlay, tightly integrated with the **Hermes Multi-Profile Gateway** and **Telegram**.

## Features
- **Floating Avatar Overlay**: Rendered via Web components inside the app, responding to the user's voice input, thinking, speaking, and idling states.
- **Voice & Speech Interface**: Uses Android's built-in Speech-to-Text and Text-to-Speech (TTS) engines to talk to the user.
- **Hermes Integration**: Routes user prompts to a running Hermes Agent API instance in the user's specified profile.
- **Clean Telegram Chatbot Sync**: Synchronizes the overlay conversation to a Telegram chat using a Telegram Bot:
  - User prompts appear formatted as `👤 <prompt>`.
  - Hermes responses appear as direct, raw text (making the bot look like it is speaking to the user directly).
  - Alerts you on warnings or errors (with indicators like `⚠️` or `❌`), while completely suppressing verbose system status logs (like `voice_listening` or `renderer_ready`) to keep the conversation thread clean and noise-free.

---

## Getting Started

### 1. Prerequisites
- **Android SDK** installed.
- **Hermes Gateway**: A running instance of Hermes Agent (e.g., containerized on `seggver` or a local machine).
- **Telegram Bot**: A bot token from [@BotFather](https://t.me/BotFather) and your chat ID.

### 2. Configuration
Create a `local.properties` file in the root of the project (you can copy from `local.properties.example` as a starting point) and fill in your details:

```properties
# Location of the SDK (used by Gradle)
sdk.dir=/Users/your_username/Library/Android/sdk

# Hermes API configuration
hermes.baseUrl=http://<HERMES_SERVER_IP>:8642/v1/chat/completions
hermes.apiKey=your_hermes_api_key
hermes.profile=your_profile_name

# Telegram bot configuration
telegram.botToken=your_telegram_bot_token
telegram.chatId=your_chat_id
```

*Note: `local.properties` is already added to `.gitignore` and will never be committed.*

### 3. Build & Install
With your phone connected via USB and USB Debugging enabled, run:
```bash
./gradlew installDebug
```

---

## Project Structure
- `app/src/main/java/.../avatar/`: Contains the overlay service (`AvatarOverlayService.kt`), diagnostics/logging helper (`AvatarDiagnostics.kt`), and configuration loading logic.
- `app/src/main/java/.../ui/main/MainScreen.kt`: The main Compose screen showing settings and status.
- `web-avatar/`: The web-based avatar frontend code that compiles and gets copied into Android `assets`.
