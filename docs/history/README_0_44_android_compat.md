# 0.44 Android compatibility / installability pass

Base: 0.43 mosaic resilience build.

Changes made to improve installation on older/lower-end Android devices:

1. Lowered app `minSdk` from 26 to 23.
   - This expands install support from Android 8.0+ to Android 6.0+.
   - I did not lower below API 23 because the app uses modern AndroidX/Compose/Room/Media3/WorkManager dependencies, and API 23 is a safer floor for this project.

2. Enabled multidex in `defaultConfig`.
   - Android 5.0+ supports native multidex, but explicitly enabling it avoids method-count packaging surprises on large dependency graphs.

3. Enabled support-library vector drawable handling.
   - This improves older-device resource compatibility.

4. Added explicit ABI filters for common phone/emulator ABIs:
   - `armeabi-v7a`
   - `arm64-v8a`
   - `x86`
   - `x86_64`

5. Added a build-time SQLite AAR ABI check.
   - The build verification task now inspects `app/libs/sqlite-android-3530200.aar`.
   - It fails early if the AAR does not contain both `arm64-v8a` and `armeabi-v7a` native libraries.
   - This is important because many older/lower-end Android phones are 32-bit. If the APK only includes 64-bit native SQLite, those devices can fail to install with a no-matching-ABI type error.

6. Forced legacy native-library extraction:
   - `packaging.jniLibs.useLegacyPackaging = true`
   - `android:extractNativeLibs="true"`
   - This is less storage-efficient, but more forgiving for older devices and native SQLite loading.

7. Declared touchscreen as optional.
   - This prevents package-manager filtering on unusual low-end Android builds, TV boxes, Chromebooks, or devices without a standard touchscreen feature declaration.

Static checks performed:
- Confirmed source has API guards around NotificationChannel, notification permission, foreground-service types, dynamic color, and WebP lossless compression.
- Confirmed previous 0.43 mosaic behavior is still present.
- Confirmed prior feature patches remain in the zip.

Still not possible here:
- Full Gradle build, because this environment cannot download the Gradle distribution/dependencies.
- Testing on actual older Android hardware.

Important local build note:
- If an older 32-bit device still will not install, check the exact install error.
- If it says `NO_MATCHING_ABIS`, your local `sqlite-android-3530200.aar` probably does not include `armeabi-v7a`.
