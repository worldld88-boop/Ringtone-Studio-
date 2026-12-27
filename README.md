# Ringtone Studio

Ringtone Studio is an Android ringtone app prototype.

## Current prototype
- 120 programmatically generated ringtone tone patterns across six labels: Classic, Melody, Soft, Digital, Nature, and Rhythm.
- Play-preview controls for each generated tone.
- Three mode selectors: Random, Sequential, and Contact (the latter two are currently UI selections only; their automation/contact assignment is not implemented yet).
- Premium plan information screen showing ₹15/month for all three modes.

## Still to implement
- Save/export generated tones as ringtone audio files and set them as the phone's default ringtone.
- Implement Random and Sequential mode behavior.
- Implement per-contact ringtone assignment and required permission flow.
- Connect subscription purchase, receipt validation, renewal and premium access.
- Add final visual polish, accessibility, device testing, and signed APK build.

## Build
Open this repository in Android Studio and let Gradle sync. Run the `app` configuration on an Android device.

## Privacy
The app does not record calls, capture microphone audio, or monitor calls in the background.