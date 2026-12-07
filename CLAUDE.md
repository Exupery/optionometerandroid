# CLAUDE.md

## Related projects

- `../Optionometer` ("oomwin", C++/Qt) is the newer desktop app. When this app's behavior should match the desktop app, check oomwin first; it wins over `../optionometercli` ("oomcli") when they differ. Don't copy either blindly: deliberate fixes are listed in README.md ("Calculations").

## Building and testing from WSL

The Android SDK and JDK are Windows installs, so run the Gradle wrapper through `cmd.exe` with Android Studio's bundled JDK:

```bash
cd /mnt/c/Users/mf/workspace/optionometermobile
JAVA_HOME='C:\Program Files\Android\Android Studio\jbr' WSLENV=JAVA_HOME cmd.exe /c gradlew.bat --console=plain :core:test :app:testDebugUnitTest assembleRelease
```

- `adb` is at `/mnt/c/Users/mf/AppData/Local/Android/Sdk/platform-tools/adb.exe`.
- Never read or print `.marketdataapitoken`.

## Testing

When making code changes, create or update tests:

- Business logic belongs in `core/` (plain Kotlin), with JUnit 5 tests in `core/src/test`.
- App-side pure logic (formatting, input validation, sorting) has JUnit 4 tests in `app/src/test`.
- Run both test tasks after changes and make sure they pass.
