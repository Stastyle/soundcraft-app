# SoundCraft

A multitrack audio studio for Android. Record or import audio onto separate tracks, edit
the clips on a BPM-synced timeline, mix with per-track faders and a 10-band EQ, and
export the result. All processing happens on the device; the app has no internet
permission.

Developed on the Samsung Galaxy S26 Ultra and the Galaxy Z Fold8 Ultra (inner and cover
displays).

## Download

Get the APK from the
[latest release](https://github.com/Stastyle/soundcraft-app/releases/latest) and open it
on the phone. Android asks once to allow installs from that source.
Requires Android 8.0 or newer.

## Features

**Projects**
- A project library with recent projects. Every project keeps its own audio and edit
  history.
- Undo and redo for edits.
- Export a complete project (all tracks, edits and audio) as a portable `.soundcraft`
  archive, and import it on another device. Audio in the archive is checked against
  SHA-256 checksums on import.

**Recording and import**
- Record from the microphone to the selected track, with a live input meter (RMS and
  peak dBFS) and clipping warning.
- Import audio files. They are copied into the project, so the project does not depend
  on the original file.

**Timeline editing**
- Move clips by dragging, trim their edges, split at the playhead and rejoin, move a
  clip to another track, add fade in and fade out.
- Clip inspector for fine timing adjustments while listening.
- Project tempo (BPM) and first-beat offset, a beat grid, snap to beat, and aligning a
  clip to the grid.
- Tempo detection from a rhythmic clip.
- A-B loop.
- Pinch to zoom the timeline, plus zoom in, zoom out and zoom-to-project buttons.

**Mixing**
- Mixer with a fader, mute and solo per track, and master output meters (dBFS).
- 10-band EQ per track, -12 to +12 dB per band.

**Export**
- Render the mix with fades, gain and EQ to WAV (16-bit PCM), AIFF (16-bit PCM) or
  M4A (AAC, 192 kbps), then save it or share it.

**App settings**
- Hold-to-move delay for clips (or instant drag), haptic feedback, beat grid and editing
  hints.

## Privacy

Projects and audio stay on the device. Nothing is uploaded, and the only permission the
app requests is the microphone, for recording.

## Build

| | |
|---|---|
| Package | `com.touchless.studio.soundcraftf6220f` |
| Language / UI | Java, Android framework Views, no external dependencies |

- **On a computer:** open this folder in Android Studio (the Gradle files are here), or
  run `gradle :app:assembleDebug`.
- **On the phone:** open it in Touchless Studio and tap Build.

A build from this repository is signed with a different key than the released APK, so
Android will not install it over the released app. Uninstall that one first.

[HANDOFF.md](HANDOFF.md) describes how the app is put together. `studio.json` is Touchless
Studio's description of the project.

Built with Touchless Studio.
