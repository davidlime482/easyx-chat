# CI on GitHub Actions

The `build` workflow runs Android CI only. Every pull request, push to `master`, and manual dispatch runs `.github/workflows/android-emu.yml`, which builds the Android debug APK and runs its emulator smoke tests. The main workflow no longer runs Linux, macOS, Windows, iOS, or desktop app build jobs. The iOS and desktop reusable workflows have no direct/manual trigger and are not called by `build`.

Each successful Android build pushed to `master` publishes `EasyX-debug.apk` as a prerelease asset attached to a commit-specific release, tagged `easyx-android-debug-<12-character-commit>`. Pull-request and manual runs upload the APK as the `android-app` workflow artifact instead.

## Starting an Android run

The main workflow runs on every pull request and push to `master`. To run the emulator workflow manually on another branch:

```sh
gh workflow run android-emu.yml --ref <branch>
```

Optional inputs:

| Input | Effect |
|---|---|
| `claude` | Also run the Claude-driven emulator test |
| `backend` | Start the test backend |
| `release` | Test the latest upstream release as a baseline |
| `armv7a` | Also build the 32-bit Arm APK |

Manual runs and pull requests do not create GitHub Releases. Each run uploads the arm64 debug APK as `android-app`; when `armv7a` is enabled it also uploads `android-app-armeabi-v7a`. Artifacts are retained for 14 days. The Android workflow details are in [android/README.md](android/README.md).

## Other workflows

The repository retains separate website and package workflows. They are independent of the Android app CI. The `ios-sim.yml` and `desktop-linux.yml` files are reusable workflows only and are not invoked by the repository's main build workflow.
