# EMO Floating Companion — Android project

This project wraps the supplied EMO HTML companion in a native Android overlay service.
It requests Android's **Display over other apps** permission and shows the WebView in a draggable floating window.

## Build requirements
- Android Studio or a compatible Android IDE/build environment
- JDK 17
- Android SDK Platform 35
- Gradle 8.7 or newer compatible with Android Gradle Plugin 8.6.1

## Build
Open this folder as a Gradle project and build the `app` debug variant. The APK is normally at `app/build/outputs/apk/debug/app-debug.apk`.

## On the phone
1. Install the APK.
2. Open EMO Floating Companion.
3. Tap **Start EMO overlay**.
4. Allow **Display over other apps** in Android settings.
5. Return to EMO; the floating companion should appear. Drag the dark EMO bar to move it; tap that bar to close the overlay.

## Notes
- This is a native overlay project, not a regular full-screen WebView wrapper.
- The uploaded HTML is bundled at `app/src/main/assets/index.html`.
- The ZIP does not include the Android SDK or Gradle distribution. It is source code, not a prebuilt APK.
- Build and test on the target phone; overlay permission and background-service behavior vary by Android version and device vendor.
