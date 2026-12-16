# Your own signing key

Android installs an update over DocScan only when it is signed with the same key. The test key
(`android/app/dev-keystore.p12`) is public, so anyone could sign a fake update that installs over the app and
reads its documents. With a private key, only your builds can do that.

**Before you switch:** Android will not install the newly signed app over the old one. In DocScan open
Settings, make an encrypted backup, uninstall the app, install the new one, then restore the backup.

1. In Git Bash, in a folder **outside** this repository, make the key and choose a long password when asked:

   ```bash
   openssl req -x509 -newkey rsa:4096 -sha256 -days 10000 -subj "//CN=DocScan" -keyout key.pem -out cert.pem
   openssl pkcs12 -export -inkey key.pem -in cert.pem -name docscan -out docscan-release.p12
   base64 -w0 docscan-release.p12 > docscan-release.txt
   ```

2. On GitHub: Settings > Secrets and variables > Actions > New repository secret. Add:
   - `DOCSCAN_KEYSTORE_BASE64`: the contents of `docscan-release.txt`
   - `DOCSCAN_KEYSTORE_PASSWORD`: the password of the `.p12` file
3. Delete `key.pem`, `cert.pem` and `docscan-release.txt`. Keep `docscan-release.p12` and its password somewhere
   safe, with a copy. If they are lost, the app can no longer be updated.

The next build says "The APK is signed with the private key". Without the secrets it warns and uses the test key.
Never commit the key or its password.
