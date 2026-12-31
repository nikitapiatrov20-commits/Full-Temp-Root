# FullTempRoot 0.9

Android diagnostics and kernel-profile catalog application.

## Included
- Existing Jetpack Compose interface and device diagnostics from 0.8.
- Searchable kernel-profile catalog (256 metadata records).
- TK diagnostic log and Fix Center reference screen.
- Restored Android project files: root Gradle settings, root plugin configuration and AndroidManifest.
- GitHub Actions workflow building a debug APK with JDK 17 and Gradle 8.9.

## Important scope
The current app does not create a temporary root session or exploit Android vulnerabilities.
Kernel profile records are metadata only; they are not executable root payloads.
A future root-session feature must integrate with an already-installed, user-authorized
root manager through its supported interface. The app must not claim root was granted
unless the manager confirms it.

## Build
Push the repository to GitHub and run the **Android APK** workflow (or push to main/master).
Download the `FullTempRoot-debug-APK` artifact from the completed workflow.
