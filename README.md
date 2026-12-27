# Hey Nithin — Conversational Android AI Agent & Task Manager

**Hey Nithin** is an open-source, voice-first Android AI assistant built in Kotlin & Jetpack Compose. It combines live hands-free Android screen control, natural conversational voice replies (Telugu, Tenglish, and English), persistent personal memory, and Gemini-style scheduled autonomous tasks.

## Features
- **Hands-Free Phone Control (`AccessibilityService`)**: Reads live UI trees and taps, types, scrolls, and launches apps automatically.
- **Actually Talks Back**: Full conversational voice loop with SpeechRecognizer (`te-IN` / `en-IN`) + natural Text-to-Speech and continuous follow-up listening.
- **Gemini-Style Tasks & Scheduled AI Routines**: Add tasks by voice or UI, and schedule recurring background AI routines via `WorkManager` that run automatically and send briefing notifications.
- **Multi-Brain Engine**: Free Google AI Studio (`gemini-2.5-flash`), OpenRouter, or Local Ollama/LAN servers.
- **Floating Interactive Pilot Mascot**: Draggable on-screen mascot that reacts to listening, thinking, acting, success, and error states. Tap to talk, long-press to open the dashboard.
- **Safety Guardrails**: Blocks banking/UPI/password apps from screen reading and asks explicit confirmation before sending messages or deleting items.

## Download APK
Open the **Actions** tab → **Build Hey Nithin APK** → download **`HeyNithin-APK`**.
