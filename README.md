# VectorAR

Android AR scanning starter for rooms and individual objects.

## v0.1 scope
- ARCore camera session
- Depth API enabled when supported
- Room and Object capture modes
- Depth samples accumulated as world-space points
- Binary glTF (.glb) point-cloud export
- GitHub Actions debug APK build

**Current limitation:** v0.1 exports a colored point cloud, not a watertight mesh or textured photogrammetry model. Mesh reconstruction and AR placement are planned follow-ups.

## Build
Open **Actions** → **Build VectorAR APK** → **Run workflow**. Download the `VectorAR-debug` artifact from the completed run.

Requirements: Android 8+, ARCore-supported device, Google Play Services for AR. Depth scanning requires Depth API support.
