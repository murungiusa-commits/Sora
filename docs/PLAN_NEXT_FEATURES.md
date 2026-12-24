# Sora — Next Features Plan

Status: **Plan only. No code written yet.** The user will attach a new release keystore before implementation starts. No third-party service is assumed until then.

**Approval:** All brainstormed features below are approved. Implementation order follows the tiers. Open decisions from the previous draft are resolved (see Section 2.8).

---

## 1. Brainstorm: most valuable next features (all approved)

Ranked by value for a music player like Sora (impact x feasibility, given the existing codebase).

### Tier 1 — High value, build next

1. **Full-screen video takeover (user suggestion)** — when a music video or Spotify Canvas is playing, let it fill the whole player screen like full-bleed artwork, with controls staying visible, and toggles to disable heavy features (lyrics, canvas, mesh, blur) that may lag on low-end phones. Default safe; allow enabling on high-end phones.
2. **Videos do not play / do not pause (bug)** — `MusicVideoEngine` exists but `musicVideoSupported` is `false` in `AndroidPlayerHost`, so music-video pictures never render in the player. Also verify the picture pauses when audio pauses (engine has `sync()` logic; needs a real-device check). Fix or re-enable deliberately.
3. **Low-end performance mode** — a single preset that turns off mesh blur, animated canvas, karaoke blur, and full-screen video heavy features. The app already has per-toggle reduce-blur/reduce-animation; a one-tap preset is higher value.
4. **Background playback reliability** — keep playback alive under Doze/battery saver, restore queue on process death, resume after call/interruption. High user-visible value.
5. **Download manager improvements** — wifi-only, queue, pause/resume, storage cap, "downloaded only" filter in library. Downloads already exist; management is thin.

### Tier 2 — Medium value

6. **Lyrics offline cache + provider fallback** — OFF. Downloaded songs already retain their lyrics, so a separate lyrics offline cache is not needed. Provider fallback (auto-switch when a provider fails) remains optional and can be added later if needed.
7. **Now-playing share card (image/video)** — already supported; improve templates/branding and add a "share to story" path.
8. **Home layout editor** — already mentioned in release notes; finish drag/reorder + per-shelf visibility (some flags exist: hideRecents, hideTopPicks, hideHomeMoods, hideHomeVideos).
9. **Accessibility pass** — larger text, screen-reader labels on player controls, reduced-motion default for TalkBack.
10. **Search filters** — filter by source, duration, video/audio, liked.

### Tier 3 — Nice to have

11. **Listening stats / Wrapped polish** — already has Sora Replay; expand.
12. **Widget actions** — play/pause/next on widgets (already 3 sizes).
13. **Cast / TV polish** — already supported.
14. **Wear OS companion** — already in codebase.

### Not in scope (already strong)

Automix/smart mix, crossfade/gapless, EQ, bit-perfect DAC, quality ceilings, multi-account YouTube, addons, WebDAV/SMB, Last.fm/ListenBrainz, Spotify Canvas, Listen Together, in-app updates, multi-language.

---

## 2. Priority feature: Full-screen video takeover

### 2.1 Goal

When a track's picture is a video (music video or Spotify Canvas), allow it to fill the entire player screen the way full-bleed artwork does, instead of a small bordered 16:9 box. Controls stay visible. Heavy features (mini-lyrics, canvas, mesh blur, karaoke) can be turned off to avoid lag on low-end phones; a "high-end phone" toggle re-enables them. Also fix video pause/playback.

### 2.2 Current state (facts from code)

- `AndroidPlayerHost.musicVideoSupported = false` and `MusicVideo` is a no-op. So music-video pictures never render in the player. Engine code (`MusicVideoEngine`, `AndroidMusicVideo`) exists and is used by mini player / nav bar thumbnails.
- `showsMusicVideo(song)` = `song.isVideo && musicVideoSupported && showsMusicVideoPicture(...)` — currently always false.
- Spotify Canvas already has a full-screen path: `spotifyCanvasOnPhone`, `spotifyCanvasFullscreen`, `spotifyCanvasPresentation`, `clipFullscreen` in `NowPlayingScreen.kt`.
- `fullBleedArtwork` setting + `fullBleedArtworkAvailable(windowWidth)` gate full-bleed artwork in Settings.
- `MusicVideoSurface` (shared) wraps `PlayerPlatform.host.MusicVideo(...)` with a `fit` flag (fit=true letterboxes, fit=false crops to fill).
- `FullscreenVideoPlayer` (landscape/in-place) already hides system bars and has `autoHideControls` option.
- `MiniLyricsPlacement` has OFF/BELOW_PHOTO/SIDE/BOTTOM/START.

### 2.3 User-facing settings to add

In `AppSettings.kt` (with keys, load in init, setters), mirrored in `PlayerSettingsSource` + `AndroidPlayerHost`:

- `fullScreenVideo` (Boolean, default **false**) — "Video takes over the screen". Main toggle.
- `fullScreenVideoFit` (enum: CROP_TO_FILL / LETTERBOX, default **CROP_TO_FILL**) — two display options, changeable anytime in settings. CROP_TO_FILL fills the screen like artwork (crops edges); LETTERBOX keeps the full frame with bars.
- `fullScreenVideoHeavyFeatures` (Boolean, default **false**) — keep mini-lyrics, canvas, mesh blur, karaoke in full-screen video mode. Off by default for performance. "Enable on high-end phone."
- `fullScreenVideoControlsAutoHide` (Boolean, default **false**) — whether controls fade out (like the existing fullscreen player). Default false = controls stay visible, per user request.
- `showMusicVideoPicture` (Boolean, default **true**) — re-enable music-video pictures. Default true after the pause fix is verified.

Naming TBD; final names chosen at implementation to match existing string style.

### 2.4 Behavior

When `fullScreenVideo` is on and a video is the picture (`videoMode` true, or Spotify Canvas active):

- Video fills the player area edge-to-edge using the chosen fit (crop-to-fill or letterbox), like `fullBleedArtwork`, instead of the small 16:9 box.
- System bars hidden (reuse `HideSystemBars`).
- Controls (title, scrubber, transport, quality) stay visible by default (`autoHideControls = false`); optional auto-hide via setting.
- Heavy features gated by `fullScreenVideoHeavyFeatures`:
  - If false: disable mini-lyrics strip, disable Spotify Canvas mesh/backdrop blur, disable karaoke blur, keep canvas off. (Reduce GPU/CPU work.)
  - If true: allow all of the above.
- On low-end detection (optional): default heavy features off; expose "I have a high-end phone" toggle = `fullScreenVideoHeavyFeatures`.

### 2.5 Video pause fix

- `MusicVideoEngine.sync()` already sets `exo.playWhenReady = false` when audio not playing and seeks. But `AndroidMusicVideo` only claims the surface while foreground. Need to verify on device that pausing audio pauses the picture. If not, ensure `sync()` is called on pause and that `playWhenReady` follows.
- Re-enable music videos: set `musicVideoSupported = true` (or read from `showMusicVideoPicture` setting). Default true after pause fix verified, else default false with toggle.

### 2.6 Implementation steps (ordered)

1. **Settings layer** (`AppSettings.kt`): add flows + keys + loaders + setters for the new settings. Follow existing pattern (MutableStateFlow, KEY_ const, load in init, setter persists).
2. **Player host bridge** (`PlayerSettingsSource`, `AndroidPlayerHost`): expose new flows; set `musicVideoSupported` from `showMusicVideoPicture`.
3. **NowPlayingScreen**:
   - Read new settings.
   - In video/full-screen-canvas path, when `fullScreenVideo` on, render video full-bleed (crop or letterbox per fit) and pass `autoHideControls = fullScreenVideoControlsAutoHide`.
   - Gate heavy features (mini-lyrics, mesh, canvas) behind `fullScreenVideoHeavyFeatures`.
   - Keep controls visible per setting.
4. **FullscreenVideoPlayer**: honor `autoHideControls` (already param). Ensure controls stay visible when false.
5. **MusicVideoPlayer.kt** (pause fix): ensure `sync()` called on pause; `playWhenReady` follows audio.
6. **Strings**: add `full_screen_video`, `full_screen_video_subtitle`, `full_screen_video_heavy_features`, `full_screen_video_crop`, `full_screen_video_letterbox`, `show_music_video_picture`, etc. in `values/strings.xml` (English first; locales later).
7. **SettingsSheet**: add rows in the player/artwork section, mirroring full-bleed artwork row, gated by `fullBleedArtworkAvailable(windowWidth)` or a new `fullScreenVideoAvailable`. Include a crop/letterbox selector.
8. **Tests**: unit tests for settings load/persist if pattern exists; run `:app:testDevDebugUnitTest`.

### 2.7 Files to touch (expected)

- `app/src/main/java/com/music/bitchord/data/settings/AppSettings.kt`
- `app/src/main/java/com/music/bitchord/ui/player/AndroidPlayerHost.kt`
- `sharedUi/.../ui/player/PlayerHost.kt` (PlayerSettingsSource + MiniLyricsPlacement if needed)
- `sharedUi/.../ui/player/NowPlayingScreen.kt`
- `sharedUi/.../ui/player/MusicVideoLayout.kt` (FullscreenVideoPlayer autoHide already param)
- `app/src/main/java/com/music/bitchord/ui/screens/SettingsSheet.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/main/java/com/music/bitchord/ui/player/MusicVideoPlayer.kt` (pause fix)
- `app/src/main/java/com/music/bitchord/MainActivity.kt` (engine attach already there)

### 2.8 Resolved decisions

- **Music videos re-enabled:** yes. `musicVideoSupported` becomes true (gated by `showMusicVideoPicture`, default true) after pause fix verified.
- **Crop vs letterbox:** both options, user-changeable in settings anytime (`fullScreenVideoFit`). Default crop-to-fill to match artwork.
- **Lyrics offline cache:** off (downloaded songs retain lyrics). Provider fallback optional later.
- **New keystore:** user will attach a new release keystore before implementation. Use it for signing in the armv7 workflow; if not provided, leave signing as-is. Never store keys in files or chat.

### 2.9 Definition of done

- New settings persist and appear in Settings (including crop/letterbox selector).
- Full-screen video mode fills the screen with controls visible.
- Heavy-features toggle works (off = no lyrics/canvas/mesh blur in that mode).
- Video pauses when audio pauses (verified on device).
- Music-video pictures render (`musicVideoSupported` true).
- `:app:testDevDebugUnitTest` passes.
- Build + release via existing armv7 workflow; no crash in ui-screens logcat.

---

## 3. Implementation plans for other approved features

### 3.1 Low-end performance mode

Goal: one-tap preset turning off mesh blur, animated canvas, karaoke blur, and full-screen video heavy features.

- Add `lowEndPerformanceMode` (Boolean, default false) in `AppSettings.kt`.
- When on, force: reduce blur, reduce animation, disable canvas, disable mesh, disable karaoke blur, set `fullScreenVideoHeavyFeatures` false.
- Add a single toggle row in SettingsSheet (performance section).
- Files: `AppSettings.kt`, `SettingsSheet.kt`, `strings.xml`, `PlayerSettingsSource`/`AndroidPlayerHost` if needed.
- Done: toggle persists; heavy features off when on; unit tests pass.

### 3.2 Background playback reliability

Goal: keep playback alive under Doze/battery saver, restore queue on process death, resume after call/interruption.

- Audit `BitChordApplication`, media session / foreground service setup.
- Ensure foreground service with proper notification; request battery-optimization exemption prompt (user-consented).
- Persist queue + position; restore on process death via saved state.
- Handle audio focus changes (pause on call, resume after).
- Files: `BitChordApplication.kt`, player service classes, `MainActivity.kt`.
- Done: playback survives Doze in manual test; queue restores after kill; unit tests pass.

### 3.3 Download manager improvements

Goal: wifi-only, queue, pause/resume, storage cap, "downloaded only" filter in library.

- Extend download service: queue management, pause/resume, wifi-only flag, storage cap with eviction.
- Add "downloaded only" filter in library screen.
- Files: download-related classes under `data/`, library screen.
- Done: features work; unit tests pass.

### 3.4 Now-playing share card

Goal: improve templates/branding; add "share to story" path.

- Extend existing share card code with new templates and a story-format export.
- Files: share card classes, `strings.xml`.
- Done: new templates render; share-to-story works on device.

### 3.5 Home layout editor

Goal: finish drag/reorder + per-shelf visibility.

- Use existing flags (hideRecents, hideTopPicks, hideHomeMoods, hideHomeVideos); add editor UI.
- Files: `HomeScreen.kt`, `SettingsSheet.kt` or new screen, `AppSettings.kt`.
- Done: reorder persists; shelves toggle; unit tests pass.

### 3.6 Accessibility pass

Goal: larger text, screen-reader labels on player controls, reduced-motion default for TalkBack.

- Add contentDescription to player controls; respect system font scale; default reduce-motion when TalkBack on.
- Files: `NowPlayingScreen.kt`, `SettingsSheet.kt`, theme.
- Done: labels present; reduced motion applies.

### 3.7 Search filters

Goal: filter by source, duration, video/audio, liked.

- Add filter chips to search screen; wire to query.
- Files: search screen, search data layer.
- Done: filters work; unit tests pass.

### 3.8 Tier 3 (polish)

- Listening stats/Wrapped polish, widget actions, Cast/TV polish, Wear OS companion — minor enhancements only when Tier 1/2 done.

---

## 4. New keystore (pending)

The user will attach a new release keystore before implementation starts. Until then, this plan assumes no new signing material. When provided:
- Configure signing in `.github/workflows/armv7.yml` using the keystore (via repo secrets / Convex-style secret handling; never commit the keystore or passwords).
- If no keystore is provided, leave signing as-is and still build the APK.
- Update this plan's release steps accordingly.

No third-party service is assumed beyond the keystore.

---

## 5. Next action

Confirm this plan (all features approved; decisions resolved in 2.8), then wait for the new release keystore before coding. Start implementation with Section 2 (full-screen video takeover) as priority.
