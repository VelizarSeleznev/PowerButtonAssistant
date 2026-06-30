# Avatar Agent Overlay Research

Date: 2026-06-30

## Product direction

The project should become a phone-level voice assistant with a persistent avatar, not a standalone chatbot.

Primary interaction:

- A small floating avatar overlay is visible above other apps.
- Long-press/hold on the avatar starts push-to-talk.
- The spoken request is sent to an external agent backend.
- The agent can answer with voice, optionally animate the avatar, and eventually operate the phone through Android accessibility / assistant APIs.

Secondary interaction:

- Tap the avatar to open a compact command surface.
- The surface has a text field for silent input, a minimal transcript, and basic controls.
- Full chat history is not the core product; text history can live in Telegram, Hermes, or another agent interface.

Future wallpaper mode:

- A live wallpaper can render the same avatar.
- Wallpaper mode should be treated as passive / ambient first.
- Active agent interaction should stay in the overlay because live wallpapers are not a reliable place for rich input, microphone sessions, or cross-app control.

## Current project fit

The current Android app already has useful primitives:

- `VoiceInteractionService` / `VoiceInteractionSession` are registered in `AndroidManifest.xml`.
- `MyInteractionSession` can request assist context and screenshot flags.
- `OverlayService` already models delayed hold activation.
- The UI is Compose-first and currently shows an assistant sheet over the captured screen.

This means the next architecture should add avatar and agent layers around the existing session flow instead of replacing the app.

## Existing apps and projects

### AIRI

AIRI is the closest conceptual reference: open-source AI companion, Live2D/VRM-style avatar direction, voice/chat integrations, and web-first architecture.

Assessment:

- Good reference for product feel and multi-provider AI integration.
- Likely not ideal as the on-device Android rendering core.
- Web/runtime overhead is risky for always-on overlay use.
- The project appears more aligned with desktop/web companion and Live2D than optimized native Android VRM.

Use it as a reference for agent/persona/provider architecture, not as the first rendering engine.

Sources:

- https://github.com/moeru-ai/airi
- https://airi.moeru.ai/

### VRoid Mobile / VRoid ecosystem

VRoid Mobile and VRoid Hub prove that mobile avatar creation / viewing is viable, but they are not an embeddable assistant runtime.

Assessment:

- Useful for model sourcing and compatibility expectations.
- Not a direct base for overlay assistant behavior.
- Export/licensing/user-model flow must be checked later if user-imported VRM becomes important.

Sources:

- https://vroid.com/en/mobile
- https://hub.vroid.com/en/

### Waidayo / mobile VTuber tools

Waidayo-style apps are closer to "VRM avatar on phone", usually with face tracking / streaming workflows.

Assessment:

- Useful benchmark for mobile VRM performance and expression control.
- Usually oriented around VTubing, not agentic phone control.
- They do not solve overlay permissions, assistant sessions, push-to-talk, or backend agent contracts.

Source:

- https://github.com/nmchan/waidayo

### Open-LLM-VTuber and similar desktop AI avatar stacks

These projects combine LLM, ASR, TTS, avatar animation, and VTuber presentation.

Assessment:

- Good reference for the voice pipeline and provider abstraction.
- Usually desktop/web first.
- Can inform backend design if the phone app becomes a thin client.

Sources:

- https://github.com/t41372/Open-LLM-VTuber
- https://github.com/uezo/ChatdollKit

## Rendering options

### Option A: Unity + UniVRM

Best for fastest high-quality VRM support.

Pros:

- Mature VRM import/runtime ecosystem.
- Good support for humanoid rigs, blendshapes, spring bones, expressions, lip sync.
- Proven Android deployment path.
- Many avatar/VTuber projects already use Unity.

Cons:

- Heavy integration into an existing native Compose Android app.
- Unity-as-a-Library adds size, lifecycle complexity, startup cost, and memory pressure.
- Overlay surfaces need careful lifecycle handling.

Fit:

- Best if avatar quality and VRM correctness matter more than app size.
- Good for first serious prototype if native rendering becomes too slow to build.

Sources:

- https://github.com/vrm-c/UniVRM
- https://docs.unity3d.com/Manual/UnityasaLibrary.html

### Option B: Native Android renderer with Filament + glTF + VRM support

Best long-term fit for a lightweight always-on overlay.

Pros:

- Lower app/runtime overhead than Unity.
- Filament is production-grade on Android.
- Better control over battery, frame rate, surface lifecycle, and overlay integration.
- Easier to keep the rest of the app native Compose/Kotlin.

Cons:

- VRM is more than glTF: expressions, humanoid mapping, spring bones, look-at, materials, constraints.
- More custom implementation work.
- Fewer ready-made Android-specific VRM examples.

Fit:

- Best long-term product architecture.
- Prototype only if we deliberately limit VRM features at first.

Sources:

- https://github.com/google/filament
- https://github.com/KhronosGroup/glTF
- https://github.com/vrm-c/vrm-specification

### Option C: WebView + three-vrm

Best for quick validation of UI/agent interaction.

Pros:

- Fastest way to render VRM without native engine work.
- three-vrm is mature in the web ecosystem.
- Easier to reuse web avatar projects and Airi-like logic.

Cons:

- WebView in an always-on overlay is likely worse for battery and latency.
- Audio/recording/render lifecycle can become fragile.
- Harder to make it feel like a native Android assistant.

Fit:

- Useful spike for product demo.
- Not recommended as final always-on renderer unless measured performance is acceptable.

Sources:

- https://github.com/pixiv/three-vrm
- https://modelviewer.dev/

### Option D: Godot / Unreal

Possible, but not the default choice.

Assessment:

- Godot has community VRM efforts, but Android overlay assistant integration is not the mainstream path.
- Unreal VRM plugins exist, but runtime size and integration complexity are likely worse than Unity for this product.

Use only if there is a strong reason later.

## Voice and agent pipeline

Minimum useful loop:

1. Hold avatar.
2. Capture microphone audio.
3. Stream or upload audio to ASR.
4. Send transcript plus screen/context to external agent.
5. Receive text response, tool calls, and optional phone actions.
6. Stream TTS audio back.
7. Drive avatar mouth/expression from TTS audio amplitude or visemes.

Recommended first backend contract:

```text
Client -> Agent
- input_type: voice | text
- text: optional transcript
- audio: optional stream/file
- screen: optional screenshot
- app_context: optional package/activity/accessibility tree summary
- conversation_id

Agent -> Client
- response_text
- response_audio_stream or tts_request
- avatar_state: speaking | thinking | idle | error
- expression: neutral | happy | focused | confused
- phone_actions: optional structured actions
```

Do not build a full local agent first. The phone app should be an avatar shell plus Android capability bridge. Hermes or another hosted/self-hosted agent should own planning, memory, tools, and long-running workflows.

## Android capability notes

Overlay:

- `SYSTEM_ALERT_WINDOW` can draw above other apps, but it is permission-sensitive and behavior varies by OEM.
- Keep the overlay small and mostly idle.
- Avoid running a high-FPS 3D renderer constantly. Render at low FPS when idle, higher FPS only while active/speaking.

Assistant session:

- `VoiceInteractionSession` is valuable because it can receive assist context and screenshots when the app is the default assistant.
- This is already partially represented in the project.

Phone control:

- Actual clicking/typing across other apps needs AccessibilityService gesture APIs or OEM/device-owner privileges.
- This should be a separate explicit permission mode.
- For safety, actions should be inspectable and interruptible.

Live wallpaper:

- Use `WallpaperService` only for ambient avatar presence.
- Do not make wallpaper the primary command interface.
- Share avatar renderer/state with overlay only if lifecycle and resource use remain sane.

Sources:

- https://developer.android.com/reference/android/Manifest.permission#SYSTEM_ALERT_WINDOW
- https://developer.android.com/reference/android/service/voice/VoiceInteractionSession
- https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#dispatchGesture(android.accessibilityservice.GestureDescription,%20android.accessibilityservice.AccessibilityService.GestureResultCallback,%20android.os.Handler)
- https://developer.android.com/reference/android/service/wallpaper/WallpaperService

## Recommended prototype path

### Phase 1: Product shell without VRM

Goal: prove interaction model.

- Replace the current assistant sheet with a small draggable avatar placeholder.
- Hold starts voice capture.
- Tap opens compact text input.
- Send requests to a mock or simple HTTP agent endpoint.
- Play TTS response through Android audio.
- Animate placeholder states: idle, listening, thinking, speaking.

This validates UX before committing to a renderer.

### Phase 2: Avatar renderer spike

Run two measured spikes:

- Unity + UniVRM as a separate Android sample or Unity-as-a-Library module.
- Native Filament/glTF with one constrained VRM/glTF avatar path.

Measure:

- cold start time,
- memory,
- idle CPU/GPU,
- speaking FPS,
- battery drain,
- overlay/window lifecycle stability,
- audio sync quality.

Decision rule:

- If Unity overhead is acceptable, use it for the first real avatar.
- If Unity is too heavy, continue native Filament and limit VRM features.
- Avoid WebView unless the product needs a fast demo more than a durable runtime.

### Phase 3: Agent bridge

- Define a Hermes-compatible HTTP/WebSocket bridge.
- Keep the client provider-neutral: Hermes first, but not hardcoded.
- Add screenshot/context transfer from `VoiceInteractionSession`.
- Add optional AccessibilityService action executor behind explicit user enablement.

### Phase 4: Wallpaper

- Add live wallpaper only after overlay + agent + avatar renderer are stable.
- Wallpaper should subscribe to the same avatar state but not own the interaction flow.

## Open questions

- What is "Hermes" exactly in this context: API shape, auth, streaming support, and whether it can accept screen context?
- Should ASR/TTS be local, cloud, or backend-owned?
- Is user-imported VRM required, or can the first version ship with one bundled avatar?
- Target devices and performance floor: Pixel-class only, or broad mid-range Android?
- Should phone-control actions require confirmation before executing?

## Current recommendation

Build the next product increment as a native Android overlay assistant with a placeholder avatar and external agent bridge. In parallel, test Unity + UniVRM versus native Filament for the avatar renderer. Do not start with a full custom agent and do not make live wallpaper the primary surface.

## Renderer deep dive: no-Unity path

Added: 2026-06-30

User-provided test model:

- `/Users/velizard/Downloads/VIPE_Hero__2720.vrm`
- VRM 0.x stored as GLB/glTF 2.0
- Size: about 5.8 MB
- Contains VRM 0.x extension, humanoid bone mapping, MToon material metadata, secondary animation metadata, and blendshape groups for `a`, `e`, `i`, `o`, `u`, blink, look directions, and emotion presets.

### Practical conclusion

For Android overlay without Unity, the best first renderer is native Filament through SceneView, with a small custom VRM 0.x adapter on top.

This is not a complete VRM runtime out of the box. It is a pragmatic path:

- Use SceneView/Filament to load and render the VRM file as glTF/GLB.
- Let Filament handle meshes, textures, skinning, and morph targets.
- Parse the VRM extension ourselves for expression mapping.
- Drive mouth/blink/emotion morph weights manually.
- Initially ignore or approximate MToon, spring bones, and full humanoid retargeting.

This should be enough for an overlay assistant avatar:

- idle pose / subtle animation,
- blinking,
- mouth movement from TTS/audio amplitude or simple viseme estimation,
- basic expressions like joy/focused/error,
- tap/hold interaction around the avatar surface.

### Why not AIRI renderer directly

AIRI is useful as a reference, but not as a drop-in Android renderer.

The current AIRI VRM renderer is web/Three.js based:

- `@pixiv/three-vrm`
- `three`
- Vue/TresJS scene code
- Web Audio based lip sync

Extracting it would mean embedding a WebView/WebGL runtime in the Android overlay. That may work for a demo, but it keeps the exact risk we want to avoid: JS/WebView lifecycle, higher idle overhead, and less native control over transparent overlay rendering.

Useful pieces to copy conceptually:

- audio-driven lip sync smoothing,
- blink/idle behavior,
- expression state model,
- trace/debug counters for frame timing.

Do not copy it as the primary Android renderer unless the native spike fails.

### SceneView / Filament fit

SceneView is a Compose-native Android 3D SDK built on Filament. It loads glTF/GLB models and exposes composable `ModelNode`s. Filament supports Android, glTF loading, skin animation, morph animation, and `KHR_materials_unlit`, all relevant to the provided VRM 0.x file.

Important overlay detail:

- SceneView has `SurfaceType.Surface` for best performance.
- SceneView also has `SurfaceType.TextureSurface`, backed by `TextureView`, which renders inline with Compose and supports alpha blending.
- For `SYSTEM_ALERT_WINDOW` overlay, `TextureSurface` is the likely first choice because the avatar window needs transparency and Compose controls around it.

Risks:

- VRM `MToon` is not natively supported by Filament gltfio; the model will initially render through fallback glTF/PBR/unlit material data.
- VRM spring bones / secondary animation need custom implementation if we want hair/clothes physics.
- VRM 0.x expression groups must be parsed from the `VRM.blendShapeMaster` extension and mapped to Filament morph target weights.
- Need to verify whether all expression targets beyond the first few morph weights can be driven reliably on the target device/Filament version.

### First native renderer spike

Create a small Android-only spike inside the existing app or as a separate sample module:

1. Copy the `.vrm` into app assets.
2. Load it with SceneView `rememberModelInstance`.
3. Use `SurfaceType.TextureSurface` and `isOpaque = false`.
4. Put it inside a draggable overlay-sized Compose surface.
5. Confirm the window background is transparent above other apps.
6. Parse the VRM JSON chunk from the GLB and extract:
   - humanoid bone map,
   - `blendShapeMaster.blendShapeGroups`,
   - target morph names,
   - MToon material hints.
7. Drive simple animation:
   - blink every few seconds,
   - mouth open/close from a sine wave or audio amplitude,
   - switch joy/focused/error expressions from app state.
8. Measure:
   - load time,
   - memory,
   - idle CPU/GPU,
   - battery at idle,
   - overlay touch handling,
   - transparency/cropping across launcher and third-party apps.

Success criteria:

- Model renders in a transparent overlay.
- Tap and hold events are reliable.
- Mouth/blink morphs visibly work.
- Idle rendering can be throttled or paused without breaking the overlay.
- App remains much smaller and simpler than a Unity integration.

### Fallback renderer options

If SceneView/Filament cannot drive the VRM morph targets well enough:

1. Use WebView + AIRI/three-vrm for an MVP demo only.
2. Reconsider Unity + UniVRM only if native/WebView paths fail.
3. Check Godot VRM addons only as a third path; Android overlay integration is likely more work than SceneView.

### Hermes observations

Current server inspection showed:

- Hermes is running on `seggver` in Docker.
- Hermes has a gateway API-server adapter in code with OpenAI-compatible endpoints such as `/v1/chat/completions`, `/v1/responses`, `/v1/runs`, and `/api/sessions/{session_id}/chat`.
- The API-server adapter advertises `audio_api: false` and `realtime_voice: false`.
- Local Hermes config has STT/TTS configured, but this appears platform-side rather than a stable external mobile audio API.
- For this Android app, the clean path is: app records audio, app performs ASR or uses a small speech endpoint, app sends text plus optional screenshot/context to Hermes, app performs TTS locally or through a dedicated TTS provider.

Before implementation, Hermes needs either:

- `api_server` enabled and reachable from the phone, ideally over Tailscale/VPN; or
- a small bridge service next to Hermes that exposes exactly the mobile contract this app needs.

### Hermes API status

Updated: 2026-06-30

Hermes API server is enabled on `seggver` for the initial phone integration.

- URL on Tailscale: `http://100.71.63.12:8642`
- Auth: `Authorization: Bearer <key>`
- Key file on server: `/home/egg/.hermes/mobile-api-key`
- Config file: `/home/egg/.hermes/config.yaml`
- Config backup prefix: `/home/egg/.hermes/config.yaml.bak-api-*`
- Bind address is the Tailscale IP, not `0.0.0.0`.

Verified endpoints:

- `GET /health`
- `GET /v1/capabilities`
- `GET /v1/models`
- `POST /v1/chat/completions`

Observed capabilities:

- `chat_completions: true`
- `responses_api: true`
- `run_events_sse: true`
- `session_chat: true`
- `audio_api: false`
- `realtime_voice: false`

Security note:

- Hermes warns that this API can dispatch terminal-capable agent work and the current terminal backend is local/unsandboxed.
- Keeping the bind on Tailscale plus a strong bearer key is acceptable for a first private prototype.
- Before wider exposure, switch Hermes terminal execution to a sandboxed backend and add explicit mobile-side confirmation for risky tool/action requests.

### AIRI overlay portability

AIRI's overlay is not a native Android overlay renderer. It is effectively a desktop/web approach:

- Electron-style transparent / always-on-top windows.
- Web renderer with Three.js and `@pixiv/three-vrm`.
- AIRI stage UI supports a transparent background mode.
- Mouse pass-through / overlay behavior is controlled at the Electron window layer.

This means there are two realistic ways to reuse AIRI:

1. WebView port:
   - Embed a stripped AIRI stage/three-vrm bundle in an Android `SYSTEM_ALERT_WINDOW`.
   - This gives the broadest VRM compatibility fastest.
   - It is less native, more fragile under Android overlay lifecycle, and likely heavier at idle.

2. Native reimplementation of AIRI behavior:
   - Keep AIRI's state machine ideas: idle, listening, thinking, speaking, expressions.
   - Reuse the lip-sync/blink algorithms conceptually.
   - Render with SceneView/Filament.
   - This is more work, but better aligned with a fast persistent phone overlay.

Current recommendation:

- Start with SceneView/Filament because Android overlay transparency and lifecycle matter more than full VRM compatibility on day one.
- Keep WebView + AIRI/three-vrm as a fallback compatibility mode if native VRM support becomes too expensive.
- Do not try to "extract" AIRI renderer as a small native component; it is not structured that way.
