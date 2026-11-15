# Original learning audio (current: audio-only)

- No video Activity, iframe player, YouTube playback, or Home video/audio handoff in the Android app. Playlist entries open AudioPlayerActivity directly. Web home listens through trusted `/__audio/play?videoId=...` navigation in the new app; ordinary browsers play the independently hosted original English MP3.
- Existing lesson IDs and persisted playlist order/removals are retained. The ID is a catalog key; it no longer implies a video playback action. Missing original audio is explained/excluded, never replaced with YouTube or generated TTS.
- Media3 1.3.1 ExoPlayer + MediaSessionService handles playback, audio focus, noisy-route handling, media notification and background service. Explicit `addSession` registers notification/FGS ownership on creation.
- Home/Settings navigation does not stop native audio. Pause/next/previous are available in the player and media notification; the player has an explicit stop button.
- English-only switches between independent full/English MP3s, resetting that item's position while retaining pause state. Repeat-one/all/once apply to audio.
- Public catalog: https://baro-english.dilemma4005.chatgpt.site/audio-catalog.json . Only content-addressed `/audio/<sha256>.mp3` paths are accepted. Fresh catalog preferred, valid cache on errors.
- Storage is Cloudflare R2 through the Sites Worker, not this PC at playback time. Production originals only, no YouTube extraction. The PC's `baro-audio-sync.timer` registers published daily production originals; existing uploads remain playable with PC off. Initial catalog has 55 expressions, including all 19 default lessons.
- Sites home is audio-only as of version 11. Channel RSS remains a source of latest lesson metadata; channel videos and upload jobs were not deleted or changed.

## Verification

`bash gradlew assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug`

`adb shell am instrument -w com.example.baroenglish.test/com.example.baroenglish.AudioPlaybackProbe`

The probe uses local copies of verified production-original MP3s. It verifies screen-off progress, media notification controls, pause/mode changes, repeat-one/all/once-end, MainActivity not stopping native audio, playlist navigation to the requested AudioPlayerActivity, and absence of the video Activity from the manifest. This is not proof of device remote streaming. Production browser audio playback and native device verification remain separate evidence sets in `outputs/baro-audio-only-20261112/` in the workspace.
