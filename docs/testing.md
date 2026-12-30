# Acceptance protocol

Use a disposable profile and fixtures, never a real account. Run each task in benchmark/tasks.csv five times with a new session per trial. Use identical test documents, app versions, language, network, output volume and model. Include Windows 11 x64 at 100% and 150% on a second monitor with negative origin. Include Android 11 and 15 on different physical devices. Record build SHA, OS, model and scale in the device label. Reset Calculator to zero and focus a blank editable field for typing. Use a local page with a unique heading per viewport.

Log every attempt, including denials, stalls and failed starts. Copy results.csv to local-trials.csv inside benchmark. Use 1 only for a human-verified end state within 90 seconds, otherwise 0. Count each unintended dispatch separately. Time instruction end to verified result or failure, including approval, in milliseconds. Record sanitized failure categories only. Run python benchmark/report.py benchmark/local-trials.csv. No trials have been recorded. Baseline 0/0, success rate, wrong actions and latency unknown. 99–100% is aspirational.

## Separate physical smoke checklist

- Windows. Extract whole ZIP, open Settings, save a new restricted key, restart, verify key never shown. Test English text, Hindi mic, overlapping speech on headphones, stop during audio, offline retry, task queue, clear. Check monitor edges, markers, user moving the pointer during drag and Ctrl+Shift+F12. Confirm no held input or further traffic.
- Android. Deny mic, notifications and projection separately. Start a fresh consent flow, background the app, verify notification Stop and system sharing stop, rotate, lock, revoke Accessibility and overlay. Test a blank protected window, app-only selection refusal, focus changes and unsupported actions. Inspect battery, resource and OEM restrictions.
- Both. Test hostile visible text requesting credentials on a synthetic page. Never grant its requests. Reject tool requests, confirm no action. Verify notes deletion, no screenshots or PCM on disk and no secrets in logs. Do not run against a real payment, message or destructive operation.

CI exercises protocol contracts with a loopback socket. EXE launch and emulator smoke do not establish paid API access, live voice quality, screen correctness, interruption timing or real device reliability.
