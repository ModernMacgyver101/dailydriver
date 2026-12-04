Daily Driver
An advanced companion app for Even Realities G1 & G2 Smart Glasses
Daily Driver is a comprehensive, open-source Android companion application designed specifically to supercharge the capabilities of the Even Realities G1 and G2 smart glasses, along with their companion Even R1 Ring. Built with Kotlin and Jetpack Compose, the app focuses heavily on privacy, offline capabilities, custom hardware integrations, and on-device AI tools.
The application entirely replaces the need for the official OEM app by handling everything from initial Bluetooth LE pairing and firmware protocol translation (via the EvenHub and Mentra SDKs), to displaying a highly customizable, always-on smart dashboard directly on your glasses HUD.

<img width="608" height="1341" alt="image" src="https://github.com/user-attachments/assets/26d1c2cf-4714-4e6c-a849-a6295fb7e5de" />

<img width="608" height="1341" alt="image" src="https://github.com/user-attachments/assets/597d3b19-8150-4daf-8cb0-1612d55e19f7" />



Here is a summary of its core features and capabilities:
1. Live HUD & Dashboard Engine
At the heart of the app is a powerful MiniAppEngine that constantly drives the content on the glasses' monochrome display. The primary "Dashboard" shows a clean, two-corner layout featuring the current time, date, local temperature, weather condition, active notifications, and upcoming calendar events.
•
You can navigate through various "Dashboard Cards" using gestures on the glasses temple or by swiping the Even R1 Ring.
•
It actively intercepts and decodes raw hardware IMU (accelerometer/gyro) data and BLE swipe/tap notifications in real time to update the HUD at 60fps with zero latency.
2. Integrated AI Helper (Ollama / Local LLMs)
Daily Driver includes a built-in AI Voice Assistant that puts privacy first.
•
Wake Word & Voice Input: You can activate the assistant by speaking a customizable wake word (using the built-in offline Vosk speech engine) or by using a long-press hardware gesture.
•
Ollama Integration: Voice requests are transcribed to text and sent directly to a self-hosted Ollama server (or a local on-device LLM model) bypassing corporate clouds.
•
HUD Streaming: The response from the AI is streamed token-by-token directly to your glasses HUD, paginating automatically so you can read long responses by swiping up/down with the R1 ring.
3. Live Language Translator
The app features a continuous translation mode perfect for conversations or travel.
•
When activated, it continuously streams audio from the glasses' built-in microphone.
•
It automatically segments your speech and uses the AI LLM (via a specialized prompt override) to identify the spoken language and translate it into English.
•
The translated text and detected language are actively pushed to the glasses display in an uninterrupted, looping cycle until you stop it.
4. Teleprompter
Designed for presentations or reading long-form text without breaking eye contact.
•
You can paste a full script into the phone app.
•
When activated, it formats and displays 12 words at a time on the glasses display.
•
A background engine automatically calculates the required scrolling delay based on a customizable "Words Per Minute" (WPM) setting. You can tap the glasses temple to pause/play, and swipe forward/back to adjust the WPM reading speed on the fly.
5. Meeting Summaries & Voice Notes
Daily Driver turns the glasses into a powerful productivity and transcription tool.
•
Voice Notes: You can tap a button to record voice memos. The glasses microphone captures your voice, Vosk transcribes it completely offline, and saves it to a persistent "Notes" dashboard card.
•
Meetings: You can record full meetings using the glasses microphone. Once the recording finishes, the full transcript is sent to your AI LLM host to generate automatic action items, meeting minutes, and summaries.
6. Smart Notification & Alert Mirroring
The app runs a background Android NotificationListenerService that catches incoming alerts from your phone.
•
It filters, formats, and pushes important alerts (like text messages or priority app notifications) directly to the HUD.
•
Message notifications are automatically pinned to the top of your dashboard, and stacked alerts can be viewed in detail on a dedicated "Notifications" card.
7. Device Health & Telemetry
A comprehensive "Health" and "Metrics" suite monitors the status of your wearable hardware.
•
It tracks the battery life of the glasses, the charging case, and the R1 Ring.
•
It decodes raw photoplethysmography (PPG) sensors from the R1 Ring to calculate heart rate and active step counts.
•
You can calibrate the internal Head Tilt sensors to trigger specific UI interactions (like waking the display by looking up).
