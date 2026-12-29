# Permanent Release Signing Guide

Android rejects an APK update with *"App conflicts with an existing package"* if the new APK is signed with a different certificate than the installed version.

## 1. Create a permanent keystore once

Run locally (never commit the `.jks` file to Git):

```bash
keytool -genkeypair -v \
  -keystore elitemotion-release.jks \
  -alias elitemotion \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass "YOUR_STRONG_PASSWORD" \
  -keypass "YOUR_STRONG_PASSWORD" \
  -dname "CN=Elite Motion,O=Elite Motion,C=IN"
```

## 2. Export the keystore as Base64

```bash
base64 -w 0 elitemotion-release.jks > elitemotion-release.jks.b64
```

## 3. Add GitHub Actions Secrets

Open **Settings → Secrets and variables → Actions** on `duplexspy/EliteMotion` and create:

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Contents of `elitemotion-release.jks.b64` |
| `ANDROID_KEYSTORE_PASSWORD` | Your keystore password |
| `ANDROID_KEY_ALIAS` | `elitemotion` |

Once configured, `.github/workflows/release-android.yml` signs every release APK with the exact same key so every update installs cleanly over the previous version.

## 4. Application ID & Google Drive OAuth SHA-1

- **Release package name**: `app.elitemotion`
- **Tester package name**: `app.elitemotion.tester`
- **Test copy package name**: `app.elitemotion.test`

When configuring Google Drive Backup (`drive.file` scope) in Google Cloud Console, register the Android OAuth 2.0 client ID using package name `app.elitemotion` and the SHA-1 fingerprint from:

```bash
keytool -list -v -keystore elitemotion-release.jks -alias elitemotion | grep SHA1
```
