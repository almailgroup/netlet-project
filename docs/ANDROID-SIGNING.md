# Signing the Android app

Every Android app is signed with a key. Until NetLet has its own, the Android
workflow signs each APK with the GitHub runner's own debug key, which is a new
key on every run. Two things follow, and both are why NetLet needs a key of
its own:

- **An APK will not install over the last one.** Android installs an update
  only when it is signed by the same key, so each new APK from the workflow
  has to be installed after uninstalling the old one (losing its sign-in).
- **Continue with Google cannot work.** Google answers an Android app only
  when an Android client in Google Cloud names the app's package and the
  SHA-1 fingerprint of its signing key. A key that changes every build has a
  new fingerprint every build.

The key is made once, kept by NetLet, and handed to the workflow as four
repository secrets. Lose the file or its passwords and the app can never be
updated under the same name on Google Play, so keep a copy somewhere safe.

## 1. Make the key (once)

With Android Studio: **Build → Generate Signed App Bundle or APK → APK →
Next → Create new…**, and fill in:

- **Key store path**: somewhere safe, file name `netlet.jks`
- **Password** (for the key store) and, under **Key**, an **Alias** (`netlet`)
  and its **Password**
- **Validity (years)**: 25 or more
- **First and Last Name**: NetLet; **Organization**: the company; **Country
  Code**: KW

Press **OK**, then **Cancel** — only the key file is needed, not the APK.

Or, with Java installed, in a terminal:

```
keytool -genkeypair -v -keystore netlet.jks -alias netlet -keyalg RSA -keysize 2048 -validity 10000
```

It asks for the two passwords and the names, and writes `netlet.jks`.

## 2. Turn the file into text

The secret is the file written as base64 text.

- **Mac**: `base64 -i netlet.jks | pbcopy` (it is then on the clipboard)
- **Windows** (PowerShell): `[Convert]::ToBase64String([IO.File]::ReadAllBytes("netlet.jks")) | Set-Clipboard`

## 3. Give it to the workflow

On GitHub: the repository → **Settings → Secrets and variables → Actions →
New repository secret**, four times:

| Name | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | the text from step 2 |
| `ANDROID_KEYSTORE_PASSWORD` | the key store's password |
| `ANDROID_KEY_ALIAS` | the alias, `netlet` |
| `ANDROID_KEY_PASSWORD` | the key's password |

## 4. Check it, and read the fingerprint

Run the **Android** workflow (Actions → Android → Run workflow). Its step
**"Use NetLet's signing key"** prints the key's SHA-1 and SHA-256
fingerprints. They are public — they say which key signed an app, nothing
more. The SHA-1 is what Google Cloud's Android client asks for
(`docs/SUPABASE-AUTH.md`, Sign in with Google).

The first APK signed with NetLet's key will not install over one signed by a
runner's key: uninstall NetLet once, then install it. Every APK after it
installs over the last.
