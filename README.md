# ARASH VPN (Android) — draft, not yet compiled

Built on the Aether core by CluvexStudio (AGPL-3.0). Publish your source under the same license; credit the core, keep your own name.

## Build the APK with no Android Studio
1. Create a GitHub account and a new repository (private is fine).
2. Upload everything in this folder, including the hidden `.github` folder.
3. Open the repo, tab **Actions**, run **Build APK** (it also runs on every push).
4. When it is green, open the run and download **ARASH-VPN-apk** (a zip with `app-debug.apk`).
5. Copy the APK to your phone, open it, and allow "install unknown apps" when asked.

The workflow downloads the Aether core v2.5.0 (arm64) and checks its SHA-256, and the hev-socks5-tunnel AAR 2.21.0.

## Notes
- arm64 phones only (most phones since 2017).
- targetSdk is 28 on purpose, so the app may run the Aether binary from its own storage. Fine for sideloading, not for Google Play.
- Never compiled or run by the author. If the build fails, send the red error text from the Actions log.
- `--handshake-via` works only for countries whose Cloudflare node your line reaches (the docs say DE works from Iran). Test each country.
- Aether flags are from its docs, not tested on a phone.
