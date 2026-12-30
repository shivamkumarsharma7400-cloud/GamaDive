# Reference inventory

Scope is the public desktop assistant named in the brief. REA skill v64 guided evidence classification and routing. No package, logged-in session or recording was supplied. No REA MCP, CLI, runtime instrumentation, binary inspection or analysis engine was used. No other product assets or code were imported. IDs below are local citations to visible first-party text, not REA runtime IDs.

* E1 [Product guide](https://learn.chatgpt.com/docs/features/skydive), introduction and Windows setup. The guide describes a taskbar entry, text box, voice activation, a screen permission flow and a Stop control. It describes seeing live screen video and hearing the mic, adding annotations and clicking, scrolling and typing during speech.
* E2 [Product guide](https://learn.chatgpt.com/docs/features/skydive), Interrupt and steer and Configuration. Describes switching input modes, mouse or keyboard takeover, stop by double Escape, a reopen shortcut and speed settings.
* E3 [Announcement](https://openai.com/index/meet-skydive/). Describes revising a request mid-task. The [launch video description](https://www.youtube.com/watch?v=PTuBIC_1tmc) describes phased rollout. Availability varies by account and release.

| Question | Evidence and confidence | GamaDive decision |
|---|---|---|
| Desktop composer, live observation, actions | E1 high for documentation, actual runtime unresolved | Compact topmost window, opt-in screen and mic, bounded tool calls |
| Interruption, takeover, speed | E2/E3 documented, latency and exact behavior unmeasured | Explicit stop, Ctrl+Shift+F12, interrupted audio flush, best-effort manual input checks. No speed control or automatic restart |
| Branding, geometry, approval flow | No inspected client. Exact appearance and policy unknown | Own logo and Dot, per-action confirmation |
| Mobile equivalent, task queue, notes, cloud architecture, precision | Unresolved in inspected sections | Independent Android and shared session design from the brief. No inference about competitor internals |

Follow-up runtime study requires authorized access to an actual session or user-supplied recordings. Measure timing on a benign task and log differences from E1–E3. Ask before installing any new analysis software.

## E4 • public interactive preview

The Get started walkthrough in E1 showed an expanded translucent blue rounded input with white text, a waveform and circular stop control. Compact listening showed an assistant symbol above a short status capsule. This was a documentation preview, not an installed Windows or Android reference client. GamaDive uses its own Dot, a three-dot menu, explicit screen opt-in and native Android adaptations. The square ends capture as well as cancelling work.
