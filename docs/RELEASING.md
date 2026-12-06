# Releasing a new version

GitHub builds the APK for you. You only need to set up the signing key once.

## One-time setup: create your signing key

The signing key proves an APK really comes from you. Android only installs an update over the old
app if both are signed with the **same key**, so:

- **never commit it** (`*.jks` and `keystore.properties` are in `.gitignore`)
- **back it up** (password manager, private drive). If you lose it, people must uninstall the old
  app (losing their settings) to install your next version.

1. Create the key (run inside `Owlert/`; it asks you for a password and your name):

   ```bash
   keytool -genkeypair -v -keystore release.jks -alias owlert -keyalg RSA -keysize 4096 -validity 10000
   ```

2. For local release builds, copy `keystore.properties.example` to `keystore.properties` and fill in
   the passwords you chose.

3. Add four secrets to GitHub: **repo → Settings → Secrets and variables → Actions → New repository secret**

   | Secret name | Value |
   |---|---|
   | `SIGNING_KEYSTORE_BASE64` | output of `base64 -w0 Owlert/release.jks` |
   | `SIGNING_STORE_PASSWORD` | the keystore password |
   | `SIGNING_KEY_ALIAS` | `owlert` |
   | `SIGNING_KEY_PASSWORD` | the key password (same as the keystore one unless you chose another) |

## Where the key lives (keep it out of the project)

| File | What it is | Keep it |
|---|---|---|
| `release.jks` | the signing key (locked by your password) | in `~/keys/` + a backup off this computer |
| `keystore.properties` | your password in plain text | **only while** doing a local signed build |

Outside those moments, neither file should be inside the project folder.

### When you need the key on this computer

| Task | Needs the key here? |
|---|---|
| Publish a release (tag + push) | **No**, GitHub uses its secret copy |
| Install a signed test build over USB (keeps the app's data) | **Yes** |
| Re-create the `SIGNING_KEYSTORE_BASE64` secret | **Yes** (`base64 -w0 ~/keys/release.jks`) |

### Signed test build over USB

```bash
cp ~/keys/release.jks Owlert/
cp Owlert/keystore.properties.example Owlert/keystore.properties   # then fill in both passwords
cd Owlert && ./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Afterwards, remove both files again:

```bash
rm Owlert/keystore.properties Owlert/release.jks
```

## Every release

1. Bump `versionCode` (+1) and `versionName` in `Owlert/app/build.gradle.kts`, then commit.
2. Tag and push:

   ```bash
   git push
   git tag v1.0.1
   git push origin v1.0.1
   ```

3. Watch the **Actions** tab. When the *Release* workflow finishes, the APK is on the **Releases** page.

## Building a release APK locally

```bash
cd Owlert
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
```

Without `keystore.properties` this is signed with the debug key: fine for testing on your own phone,
but don't publish it.
