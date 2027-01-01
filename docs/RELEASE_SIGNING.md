# Persistent Release Signing Guide (GestureFX)

To publish **official, update-compatible** Android releases on GitHub (so newer APKs install cleanly right over older ones without uninstalling), configure one persistent signing keystore in **GitHub Actions Secrets**. Never commit `.jks`, `.keystore`, or `keystore.properties` files to git!

## 1. Generate Your Keystore Once (on your own computer)

```bash
keytool -genkeypair -v \
  -keystore gesturefx-release.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias gesturefx
```

> **Back up `gesturefx-release.jks` + passwords safely** (e.g. password manager / private Drive). Losing it means Android cannot install future updates over existing installs.

## 2. Encode Keystore to Base64

- **Linux / macOS:**
  ```bash
  base64 -w 0 gesturefx-release.jks > keystore.b64
  # (on macOS use: base64 -i gesturefx-release.jks | tr -d '\n' > keystore.b64)
  ```
- **Windows (PowerShell):**
  ```powershell
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("gesturefx-release.jks")) | Set-Content keystore.b64 -NoNewline
  ```

## 3. Add 4 Repository Secrets on GitHub

Open **GitHub → `IDKWTCH/GestureFX` → Settings → Secrets and variables → Actions → New repository secret** and add:

| Secret Name | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Full single-line content of `keystore.b64` |
| `ANDROID_KEYSTORE_PASSWORD` | Your keystore store password |
| `ANDROID_KEY_ALIAS` | `gesturefx` (or whatever alias you picked) |
| `ANDROID_KEY_PASSWORD` | Your key password |

*(Then delete the temporary `keystore.b64` file.)*

## 4. Publish an Official Release

Bump `versionCode` (strictly higher integer every release!) and `versionName` in `android/app/build.gradle.kts`, push to `main`, and push a tag (e.g., `v0.2.0` or `v1.0.0`):

```bash
git tag -a v0.2.0 -m "GestureFX v0.2.0"
git push origin v0.2.0
```

GitHub Actions (`.github/workflows/release-apk.yml`) automatically:
- Decodes your keystore safely in `$RUNNER_TEMP` and deletes it afterward
- Builds R8-shrunk `arm64-v8a` and `armeabi-v7a` release APKs
- Verifies signatures with `apksigner` and prints the certificate `SHA-256`
- Publishes an **official `Latest` GitHub Release** (`prerelease: false`)

## Optional: Local Release Signing

Create a gitignored `android/keystore.properties` file:

```properties
storeFile=/absolute/path/to/gesturefx-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=gesturefx
keyPassword=YOUR_KEY_PASSWORD
```
