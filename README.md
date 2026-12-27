# Ringtone Studio

Ringtone Studio is an Android app prototype for creating, previewing, saving and setting original ringtone tones.

## Implemented in source
- 120 programmatically generated original tone patterns across Classic, Melody, Soft, Digital, Nature and Rhythm categories.
- Search by ringtone title or category.
- Three-second audio preview for each tone.
- Save an eight-second WAV ringtone into the device's Ringtones media collection.
- Request Android's special "Modify system settings" access and set a chosen tone as the default incoming-call ringtone.
- Random button chooses a random tone and attempts to set it as the phone ringtone.
- Next button cycles through the tone list and attempts to set the next ringtone.
- No call recording, microphone capture or background call monitoring.

## Not implemented yet
- Per-contact ringtone assignment (needs contact picker, permission and contact update flow).
- Paid subscription checkout and premium entitlement verification. The UI displays ₹15/month, but no payment is taken and no premium access is activated.
- Final UI polish, build verification on a real device, and signed APK.

## Requirements
- Android 10 (API 29) or newer.
- The user must grant the app Android's special "Modify system settings" permission to change the default ringtone.
- Saving a tone creates a WAV file in the device's Ringtones collection.

## Build
Open this repository in Android Studio, sync Gradle, then build and run the app configuration on an Android 10+ device.