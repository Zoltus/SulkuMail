# SulkuMail

SulkuMail is a free, local, cross-platform email client built with Kotlin Multiplatform and Compose Multiplatform, for Android, Desktop (Windows, macOS, Linux) and iOS.

It runs entirely on your device. There is no SulkuMail server and no SulkuMail account: the app talks directly to Gmail and Microsoft, your mail is cached in an encrypted local database, and your sign-in tokens are stored encrypted on the device.

The project is at an early stage. It reads, sends and manages mail of Gmail and Outlook accounts.

## Technology Stack
- Kotlin Multiplatform - Shared code for every platform
- Compose Multiplatform + Material 3 - Shared UI
- Navigation 3 - Navigation between screens
- Ktor - HTTP client for the Gmail API and Microsoft Graph
- Koin (annotations + compiler plugin) - Dependency injection with compile-time checks
- Room + SQLCipher - Encrypted local mail cache
- KSafe - Encrypted storage for sign-in tokens
- kotlinx.serialization & kotlinx-datetime
- Google Credential Manager & Identity services - Native Android Google sign-in
- AppAuth - Android browser sign-in for Google accounts not on the phone
- MSAL - Native Android Microsoft sign-in
- OAuth 2.0 with PKCE in the browser - Desktop and iOS sign-in for Google and Microsoft

## Currently under work
**Accounts**
- [x] Google sign-in on Android (accounts on the phone)
- [x] Google sign-in on Android for any account (browser)
- [x] Outlook sign-in on Android
- [x] Google and Outlook sign-in on desktop
- [ ] Sign-in on iOS (written, not tried on an iPhone yet)
- [x] Account name, email and profile picture
- [x] Multiple accounts
- [x] Remove an account (also forgets its tokens)

**Security & Storage**
- [x] Encrypted refresh tokens
- [x] Silent access token refresh
- [x] Encrypted local mail cache (on iOS written, not tried yet)

**Mail**
- [x] Fetch Gmail mail
- [x] Fetch Outlook mail
- [x] Per-account setting for how much history to fetch
- [x] Download only changes after the first fetch
- [x] Background fetching while the app is open, or in the tray on desktop
- [x] New mail notifications on desktop and Android, as often as you choose. A click opens the mail
- [x] Notifications on phones go away when the mail is read elsewhere
- [x] Start with the computer, in the tray
- [x] Background fetching while the app is closed on Android
- [ ] Background fetching and notifications on iOS (written, not tried on an iPhone yet)
- [x] Read full mails (HTML)
- [x] Download attachments
- [x] Mark as read, star and delete, also many mails at once on desktop
- [x] Swipe to delete and pull to refresh on phones
- [x] Send mail, with attachments
- [ ] Reply and forward
- [ ] Save drafts
- [x] Search: downloaded mail right away, then the rest from Gmail and Outlook

**AI** (your own server, nothing goes through SulkuMail)
- [x] Settings for an OpenAI-compatible server, e.g. Ollama on your computer (off until you turn it on)
- [x] Summarize a mail

**User Interface**
- [x] Sidebar with each account's folders, Manage Accounts and Settings
- [x] Manage Accounts: add and remove accounts
- [x] Mail list with sender, subject, preview and date
- [x] Combined folders: mail from the folders you choose in one list, e.g. every account's inbox
- [x] Mail view with HTML, remote content blocked until allowed per mail, site or sender, links shown before they open
- [ ] Settings

## Project Setup
1. Clone the repository
    ```sh
    git clone https://github.com/Zoltus/SulkuMail
    ```
2. Open the project in IntelliJ IDEA or Android Studio.
3. Copy `local.properties.example` to `local.properties` in the project root and fill in your own OAuth client IDs. The example file explains which Google and Microsoft clients to create and where each value comes from:
    ```properties
    sulkumail.google.desktopClientId=
    sulkumail.google.desktopClientSecret=
    sulkumail.google.webClientId=
    sulkumail.google.androidClientId=
    sulkumail.google.iosClientId=
    sulkumail.microsoft.clientId=
    sulkumail.microsoft.androidSignatureHash=
    ```

## Running
- Android: `./gradlew :app:androidApp:assembleDebug`
- Desktop: `./gradlew :app:desktopApp:run` (hot reload: `./gradlew :app:desktopApp:hotRun --auto`)
- Desktop installer (MSI, DMG or DEB for the current OS): `./gradlew :app:desktopApp:packageReleaseDistributionForCurrentOS`
- Windows installer without Java (needs Visual Studio's C++ tools): `./gradlew :app:desktopNative:msi`
- iOS: open [app/iosApp](./app/iosApp) in Xcode and run it from there.

## Tests
- Desktop: `./gradlew :app:shared:jvmTest`
- Windows app without Java, its mail view (needs Visual Studio's C++ tools): `./gradlew :app:desktopNative:test`
- Android: `./gradlew :app:shared:testAndroidHostTest`
- iOS: `./gradlew :app:shared:iosSimulatorArm64Test`
