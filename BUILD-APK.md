# Build REPLAY APK on GitHub (phone-friendly)

This repository includes a GitHub Actions workflow that builds an installable **debug APK** in GitHub's cloud. You do not need Android Studio or a computer.

## Steps
1. Upload/commit all project files to the GitHub repository's `main` branch (including the `.github/workflows/build-apk.yml` file).
2. Open the repository on GitHub and tap **Actions**.
3. Select **Build REPLAY APK**.
4. Tap **Run workflow** (if it has not started automatically after a push), choose `main`, and confirm.
5. Wait for the run to finish with a green check mark.
6. Open the completed run. Scroll to **Artifacts** and download **REPLAY-debug-APK**.
7. Extract the downloaded artifact ZIP and install `app-debug.apk` on your Android phone. Approve Android's install-from-this-source prompt if shown.

## Notes
- This produces a debug-signed APK for testing/personal installation, not a Play Store release.
- The project can build without `google-services.json` because its Gradle configuration explicitly uses the Google Services plugin's WARN strategy. Firebase-backed features may still need the correct Firebase project configuration.
- Do not commit `.env`, API keys, service-account files, signing keys, or other credentials. Configure secrets securely and rotate any key accidentally exposed in a public repository.
- This workflow is a build pipeline; the first run may reveal Kotlin/Gradle source errors that must be fixed from the Actions log.
