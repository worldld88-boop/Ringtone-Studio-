# Ringtone Studio

Ringtone Studio is an Android app for browsing, previewing, importing, saving and assigning ringtone sounds.

## Implemented in source
- 120 generated original tone patterns across Classic, Melody, Soft, Digital, Nature and Rhythm categories.
- Search, three-second preview, saved favorites and a saved-sounds view.
- Import audio from the phone using Android's document picker.
- Each Sound Library track has a three-dot action menu to download its MP3 or import it directly into Android as the phone ringtone, notification sound, alarm sound, or a selected contact's ringtone (with the relevant user permissions).
- Save generated tones as WAV files in the device's Ringtones collection.
- Set phone ringtone, notification sound or alarm sound after Android's required system-settings permission is granted.
- Choose a contact and assign the saved sound as that contact's ringtone after the user grants Contacts permission.
- Opt-in random and sequential next-call ringtone rotation: after a missed or completed call, the selected mode prepares the ringtone for the following call.
- Imported audio files are added to a persistent on-device rotation playlist (up to 100 tracks); Random and Sequential call rotation use those imported tracks when available, falling back to built-in demo tones only when the playlist is empty.
- Family and Friends contact shortcuts assign the currently imported audio to one contact selected by the user; repeat the action for each contact. Android applies each contact's custom ringtone for that contact's calls.
- The call-state receiver observes only ringing/off-hook/idle state; it does not read caller numbers or call logs.
- Premium information screen with two anonymous UPI QR payment choices; the first QR option is intentionally not displayed.

## Payment limitation
The two QR images are displayed for manual UPI payment. The app does not yet verify payments automatically or activate a 30-day Premium entitlement. A secure verification/approval service or a configured payment provider is still required. The UI does not display payee names or personal account identifiers.

## Requirements
- Android 10 (API 29) or newer.
- The user must grant Android's special "Modify system settings" access to change system sounds.
- The user must grant Contacts permission to assign a contact-specific ringtone.
- To enable automatic next-call rotation, the user must separately grant Phone state permission and Android Modify system settings access. Rotation updates the default ringtone after a call ends; Android does not provide this app a supported way to replace a ringtone already playing during an incoming call.
- QR payments must be manually verified until a secure payment backend is connected.

## Build
GitHub Actions builds a debug APK on pushes to `main` and `feature/android-ui-match-appdeploy-live`, and uploads it as the `Ringtone-Studio-debug` artifact. A debug APK is for testing; a signed release APK and real-device validation are still required before public distribution.
