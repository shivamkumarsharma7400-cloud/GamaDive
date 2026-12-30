# GamaDive

<img src="branding/logo.png" width="120" alt="GamaDive">

An experimental, approval-gated desktop and phone assistant. Use only in a disposable workspace with non-sensitive data. This is a first vertical slice. Tightly supervised use only. No measured accuracy yet.

## Download from GitHub

Open [Actions](https://github.com/shivamkumarsharma7400-cloud/GamaDive/actions/workflows/build.yml), sign in and select a successful run for main. Push, pull request and Run workflow build on GitHub-hosted runners. Download the artifacts at the bottom. Never enter a Gemini key in GitHub.

* **GamaDive-Windows-x64**. Extract the whole ZIP. Launch GamaDive.exe alongside app and runtime. Windows 10/11 x64. No separate Java installation. Unsigned preview build. Verify origin before opening.
* **GamaDive-Android-debug**. Extract android-debug.apk and install on a test device running Android 11+ (API 30, target 35). Signed with a temporary debug certificate. A new runner may use a different certificate. Switching certificates requires uninstalling the prior app, which deletes its data. Release signing and Play deployment are not configured. Use only repository secrets and a restricted release environment if added later.
* **test-report**. Open the extracted HTML report for offline contract and WebSocket tests. Confirm the matching job is green. Upload alone does not prove the emulator booted.

## First session

1. Create a fresh restricted [AI Studio key](https://aistudio.google.com/apikey) in your own account with appropriate project limits. Keep it off chat, command lines, commits and builds. Open the three-dot menu and paste into **Settings** on your device. Save. Model defaults to **gemini-live-1**. Enter a compatible BidiGenerateContent model ID without the models/ prefix. Restart the session to switch.
2. Leave screen sharing off for a first text request. Type “मुझे एक छोटी कहानी सुनाओ” and select the up arrow. It connects and sends once ready. Listen to audio and read the transcript (Show transcript on Windows). Use headphones. Tap the microphone for voice. The compact status expands on tap. The square stops the session. Try speaking over a reply. Interrupt handling depends on server voice activity detection. Use Stop for an immediate local cutoff.
3. To share, enable screen sharing in the three-dot menu. Choose a monitor in Windows Settings or grant Android full-display projection each session. Everything on the selected display can reach Google, including notifications, overlays, transcripts and other apps. Close private windows and hide notifications first. Never share a password, permission prompt, private note or secret. Background streaming can continue while the indicator is visible.
4. For Android controls, first read the disclosure and optionally enable GamaDive under Accessibility. Grant display-over-other-apps separately and select Floating controls before Start session. Accept microphone and notification requests when applicable, then repeat the mic or send action. Select the entire display. App-only or resized capture may stop. Open the target from the launcher. The floating bar returns to the composer and can pause or stop. The foreground notification has Stop. If Android restricts accessibility for sideloaded software, leave it off. No root or bypass. Text-only sessions close on backgrounding.
5. Ask for a harmless action on a test page. The assistant can propose a single step using normalized coordinates (0–1000). Verify the target, text and consequences before approving **each** step. Reject ambiguous or sensitive actions. A click can send a message, buy, delete or change a setting. There is no semantic guarantee about what a pixel does. Never approve those actions here. Screen text is untrusted. The model is instructed to ignore it as commands, but prompt injection is still a risk.
6. Pause ends capture and discards pending work. Correct stops the session so you can restart and rephrase. New text while busy queues up to five items. At most eight action requests per budget, reset on a new dispatched text task or restart. Approval expires after 20 seconds. The tool returns dispatch status with a new screen observation for model verification. Check results yourself. Stop on uncertainty. On Windows **Ctrl+Shift+F12** stops while the UI event loop is responsive. On mobile an already submitted Android gesture may finish (up to 280 ms).

## Data and limits

Windows DPAPI and Android Keystore-backed AES-GCM protect local key and note storage under the OS user. The model ID is an ordinary preference. Delete secrets and notes with Forget all or Delete saved key and notes. Clear transcript separately. Session text is in memory until cleared or process exit. No application recording or screenshot files. API errors show codes without credentials or raw server bodies. Use a trusted device. OS storage does not protect an unlocked or compromised process. Consult [Google terms](https://ai.google.dev/gemini-api/terms) for provider handling and retention.

[Live WebSocket](https://ai.google.dev/gemini-api/docs/live-api/get-started-websocket) uses v1beta, PCM16 mono at 16 kHz in and 24 kHz out, JPEG up to roughly 1 fps, server transcription and tool responses. See [models](https://ai.google.dev/gemini-api/docs/live), [limits](https://ai.google.dev/gemini-api/docs/live-api/session-management) and [pricing](https://ai.google.dev/gemini-api/docs/pricing). Without context compression, plan for up to 15 minutes audio-only or 2 minutes audio plus video where those limits apply. Actual limits and rates depend on model, region and tier. Audio, screen, replies and session time can consume quota even with little interaction. Turn off unused inputs. Network, approvals and frame sampling add latency. There is no seamless session migration. Retry delays are 1, 2 and 4 seconds with fresh context and cleared tasks. Android media sessions require a new manual start.

Personal BYOK only. For distribution build an authenticated, rate-limited backend that holds the project key, checks user entitlements and mints [constrained ephemeral tokens](https://ai.google.dev/gemini-api/docs/live-api/ephemeral-tokens). Bind model and config, one use, default one-minute start and 30-minute send windows. Use v1beta BidiGenerateContentConstrained with access_token, refresh on expiry and redact URLs. These are Live-specific bearer credentials. That backend and client mode are not implemented in this build.

## Implementation and troubleshooting

Shared Java session, transcript/status presenter, tool contracts and media port. Swing and Android views use native renderers to integrate with OS consent and input. Cost is maintaining two layouts. No Flutter, WebView or remote-control daemon.

* Windows Robot works in the selected display coordinate space, with Java UI scale set to 1 and endpoint mapping for negative origins. Test mixed DPI before relying on it. Pointer movement during drag or typing, foreground changes and some held keys interrupt control. This is best effort, not a global input hook. Focus the intended target before voice commands. No secure desktop or elevated control. A marker is temporary. Do not approve if the scene changes.
* Android Accessibility checks the active app and focused field. Only tap, swipe, scroll, focused editable text replacement and marker are supported. No arbitrary key or hover. Custom canvases, password inputs, denied permissions, overlay restrictions, split screen, rotation, battery policies or secure surfaces can limit use. Restart after rotation. Fully black frames are rejected. Partial redaction cannot be reliably detected on either platform. Do not proceed on protected content.
* 400/401/403/1008. Check the model, project access and key in Settings. 429 or disconnect. Check quota and network. Blank audio. Check output device, mic consent and sample rate support. No controls. Check selected monitor, foreground target, fresh frames and floating permissions.
* [Reference evidence](docs/evidence.md) and [device tests and benchmark](docs/testing.md).

## Rebuilding on hosted CI or a separate development machine

Keep builds off the project owner's laptop. CI pins Temurin 17.0.14+7 x64, Gradle 8.11.1, AGP 8.9.1 and Android 35. Maven Central and Google supply libraries. Runner images, action major tags and debug certificates can change, so outputs are not byte-identical. No secrets required.

On an independent builder, set JAVA_HOME and PATH for those versions. For Android, install SDK platform 35, build-tools 35.0.0 and platform-tools, set ANDROID_HOME. Run from a fresh checkout.

```
gradle -PdesktopOnly :core:check
gradle -PdesktopOnly :windows:bundle
gradle :android:assembleDebug :android:lintDebug
```

Windows packaging needs Windows x64. Run windows/build/package/GamaDive/GamaDive.exe, or use :windows:run. Package into an empty output directory. Android output is android/build/outputs/apk/debug/android-debug.apk. Install on an authorized lab device with adb install and launch GamaDive. CI also checks the APK signature and starts a clean API 35 emulator. The resized app art is checked in. tools/brand.py is an optional maintainer utility requiring Pillow and the local original Transparent folder.

