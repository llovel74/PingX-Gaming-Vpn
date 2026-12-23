# PingX Gaming VPN

PingX Gaming VPN is a native Kotlin + Jetpack Compose Android WireGuard client and gaming network optimizer built for **Android 8.0+ (API 26)** with a dedicated **Call of Duty: Mobile (CODM)** mode.

## Core Capabilities
- **Official WireGuard Integration**: Uses `com.wireguard.android:tunnel:1.0.20260102` (`GoBackend` / `GoBackend$VpnService` with Android 14+ `specialUse` foreground service declaration). No simulated VPN connection and no hardcoded servers.
- **Encrypted Configuration Storage**: Encrypts every stored WireGuard config inside Room using hardware-backed **Android Keystore AES-256-GCM**. Cloud backups and device transfers are disabled.
- **Strict Log Redaction**: Scrubs all `PrivateKey`, `PresharedKey`, and 44-character Base64 key material before writing to diagnostics logs.
- **Full WireGuard Profile Management**: Import `.conf` files from device storage (zero-permission SAF picker), paste raw config text, or create/edit profiles using the two-way Form / `wg-quick` editor with genuine Curve25519 keypair and PSK generation.
- **Real Gaming Network Telemetry**:
  - Live **Ping (ms)** via TCP handshake RTT (with ICMP reachability fallback)
  - Live **Jitter (ms)** (RFC 3550 mean inter-sample deviation)
  - Live **Packet Loss (%)** over a rolling 20-probe window
  - Live **Connection Stability** grade based strictly on measured metrics
  - On-demand **Download & Upload Speed Test** (`1 MB`, `5 MB`, or `10 MB` cap) over HTTPS
  - Automatic network monitoring via `ConnectivityManager.NetworkCallback`
- **Dedicated Call of Duty Mobile Mode**:
  - Play-policy compliant `<queries>` detection for Global, Garena, Korea, and Vietnam CODM builds, plus manual launcher app selection.
  - Optional session-level DNS presets and CODM-only split tunneling without modifying your original `.conf` file.
  - Pre-VPN Baseline vs. Active VPN measured latency comparison (with transparent notice that DNS/VPN routes do not guarantee lower ping in every region).
  - Ongoing low-noise status notification displaying live ping, jitter, loss, and stability while playing.

## Building the Android APK

### Option 1: Local Gradle Build
Requirements: **JDK 21** (or 17+), Android SDK Platform 37, internet access for Maven Central / Google Maven.
```bash
chmod +x ./gradlew
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

### Option 2: Automated GitHub Actions Build
1. Push this repository to GitHub (`main` or `master`) or manually trigger **Actions → Build Android APK → Run workflow**.
2. Download the compiled `pingx-debug-apk` artifact from the completed workflow run.
3. Optional release signing: add repository secrets `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` to generate `pingx-release-apk`.

## Installation & Real-Device Testing
1. Transfer `app-debug.apk` to an Android 8.0+ (API 26+) device or install via ADB:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
2. Open **PingX VPN** → **Servers** → **Add Tunnel** to import your real WireGuard `.conf` file (or paste text / create manually).
3. Tap the central **CONNECT** button on the **Dashboard** and approve the Android system VPN permission dialog (and notification permission on Android 13+ if you want in-game stability updates).
4. Open **CODM** tab to capture a pre-VPN baseline snapshot, choose **Full Tunnel** or **CODM Split-Tunnel**, optionally pick a session DNS preset, and tap **Connect & Launch**.
5. Verify real traffic flow under **Dashboard** (live ping/jitter/loss, RX/TX throughput) and run a bounded speed test under **Diagnostics**.
6. For uninterrupted gameplay on aggressive OEM battery savers, open **Diagnostics → Battery Optimization Exemption** and exempt PingX VPN.
