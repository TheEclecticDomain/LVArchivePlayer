# SQLite Android Dependency

LV Archive Player Alpha0.0.0 uses the local AAR:

`app/libs/sqlite-android-3530200.aar`

The Gradle `verifyRequiredLocalArtifacts` task verifies that the file exists, is a real AAR/ZIP container, is not a tiny placeholder, and contains the phone ABIs required for broad installation compatibility.

The audited Alpha0.0.0 AAR contains native libraries for all four ABIs configured by the app:

- `armeabi-v7a`
- `arm64-v8a`
- `x86`
- `x86_64`

The Sherpa/ONNX AAR is not a required dependency of the current app build.
