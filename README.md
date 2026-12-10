# Optionometer (Android)

A personal Android app for screening option trades with [Market Data](https://www.marketdata.app/) quotes. It is a narrower, mobile version of the Windows app (Optionometer, "oomwin") and the original Kotlin CLI ("oomcli").

It does three things:

- **Bull Put Spreads**: screens bull put spreads to sell for one expiration.
- **Naked Puts**: screens uncovered puts to sell for one expiration.
- **Probability Calculator**: charts the chance the underlying finishes below each price on a date.

## Project layout

| Module | Contents |
|---|---|
| `core/` | Plain Kotlin (no Android code): option models, math (normal/lognormal, Black-Scholes), margin rules, strategies, scoring, the probability curve, and the Market Data client. All business logic lives here and is unit tested on the JVM. |
| `app/` | The Android app: Jetpack Compose screens, view models, saved settings (DataStore). |

To add a strategy (e.g. bear call spreads), implement `core/.../strategy/Strategy.kt` and add it to `Strategies.all`. The home screen, results table and P/L chart pick it up automatically.

## API token

Put the Market Data token on the first line of `.marketdataapitoken` in the project root. The file is git-ignored. The build compiles the token into the app (`BuildConfig.MARKETDATA_API_TOKEN`), so **never share or publish a built APK**: anyone with the file can extract the token. After changing the token, rebuild and reinstall the app.

## Building and installing on the phone

These steps install the app from this PC onto the phone over a USB cable, using Android Studio. They are written for a Samsung Galaxy; other Android phones are similar, but some menu names differ.

Install the **release** build. It is minified, much smoother than a debug build, and still signed with the same key, so release and debug builds can replace each other.

Before starting, create `.marketdataapitoken` (see [API token](#api-token)). The token is built into the app.

### 1. Turn on Developer options (once)

Settings → About phone → Software information → tap **Build number** 7 times, entering the phone's PIN if asked. The phone says "Developer mode has been turned on", and **Developer options** now appears at the bottom of Settings.

### 2. Prepare and connect the phone (every install)

1. **Turn off Auto Blocker.** Settings → Security and privacy → **Auto Blocker** → turn it off. If **Maximum restrictions** is shown, turn that off too. Confirm with your PIN or fingerprint. While Auto Blocker is on, USB debugging is greyed out with "Blocked by Auto Blocker", and the phone refuses apps installed from the PC. Auto Blocker **turns itself back on after 30 minutes**, so do this right before installing, and do it again if the install takes longer.
2. **Turn on USB debugging.** Settings → **Developer options**. Check that the switch at the top of the screen is **On**, then scroll down to **USB debugging**. If it is off, turn it on and tap **OK** on the warning. It may have been switched off since the last install.
3. Unlock the phone and plug it into the PC with a USB cable. Some cables only charge: if the phone doesn't appear in Windows File Explorer under **This PC**, try another cable.
4. If the phone shows a USB notification (such as "Charging this device via USB"), tap it and choose **Transferring files / Android Auto**.
5. The first time, the phone asks **Allow USB debugging?** Tick **Always allow from this computer** and tap **Allow**. If this never appears, see [Troubleshooting](#troubleshooting).

### 3. Install with Android Studio

1. **Open the project.** Start Android Studio. The first time, choose File → Open, select this folder (`C:\Users\mf\workspace\optionometermobile`), and click **Trust Project** if asked. Wait for the Gradle sync to finish, which can take several minutes the first time: a progress bar at the bottom right of the window shows while it runs.
2. **Choose the release build (once).** Open the **Build Variants** panel: View → Tool Windows → **Build Variants**, or its icon in the toolbar on the left edge of the window. In the `:app` row, set **Active Build Variant** to **release**. Android Studio remembers this setting.
3. **Choose the phone.** In the toolbar at the top of the window, just left of `app ▾` and the green ▶ button, is the device dropdown. It shows the emulator (e.g. **Medium Phone API 37.0**) or **No Devices**. Click it and choose your phone. Samsung phones are listed by model number (an S24 is **SM-S921…**). If the phone isn't listed, see [Troubleshooting](#troubleshooting).
4. **Click the green ▶ Run button** (or press Shift+F10). The first release build takes a few minutes; progress shows at the bottom of the window. When it finishes, the app installs and opens on the phone. From then on it is in the phone's app drawer as **Optionometer**.
5. **Unplug the phone.** Nothing else is needed: the app doesn't need the cable or Android Studio to run, and Auto Blocker turns itself back on within 30 minutes.

### Updating

Install a new version the same way: do all of "Prepare and connect the phone", then in Android Studio choose the phone in the device dropdown and click ▶. Android upgrades the app in place and keeps its settings, as long as the app ID (`com.optionometer.android`) and the signing key stay the same.

### Other ways to install

- **Command line (Windows):** connect the phone as in "Connect the phone" above, then in Command Prompt run:
  ```
  cd C:\Users\mf\workspace\optionometermobile
  set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
  gradlew.bat installRelease
  ```
  This installs the app but doesn't open it.
- **Wireless debugging (no cable):** the phone and the PC must be on the same Wi-Fi network. In Android Studio, open the device dropdown and choose **Pair Devices Using Wi-Fi**. On the phone, go to Developer options, tap the words **Wireless debugging** (not only its switch) to open its screen, turn it on, tap **Pair device with QR code**, and scan the code Android Studio shows. Then choose the phone in the device dropdown and click ▶.
- **Copy the APK to the phone:** run `gradlew.bat assembleRelease` (with `JAVA_HOME` set as above), copy `app\build\outputs\apk\release\app-release.apk` to the phone (e.g. via Dropbox), and tap it on the phone. Auto Blocker must be off. Android asks you to let the app you tapped it in (e.g. My Files) install apps: allow it. If Google Play Protect warns about an unrecognized app, choose to install anyway.

### Troubleshooting

**The phone isn't in Android Studio's device dropdown.** In Command Prompt, run:

```
%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe devices
```

- **Nothing is listed:** if the phone does show in File Explorer, USB debugging is off. In Developer options, check that both the switch at the top and **USB debugging** are on. If they already are, turn USB debugging off and on again while the phone is plugged in and unlocked, and watch for **Allow USB debugging?** If the phone doesn't show in File Explorer either, try another cable or USB port, then install Samsung's **Android USB Driver for Windows** from Samsung's developer website.
- **`unauthorized`:** the **Allow USB debugging?** prompt wasn't accepted. Unlock the phone and look for it. If it doesn't appear, go to Developer options → **Revoke USB debugging authorizations**, then unplug the phone and plug it back in.
- **`device`:** the phone is connected. Open the device dropdown again (the phone can take a few seconds to show up), or restart Android Studio.

**USB debugging is greyed out with "Blocked by Auto Blocker".** Auto Blocker is on, possibly because it turned itself back on after 30 minutes. Turn it off again (see "Prepare and connect the phone").

**The install fails because of a signature mismatch.** The app on the phone was signed with a different key (see "Signing key" below). Uninstall it from the phone and install again. Uninstalling deletes the app's settings.

### Signing key

Builds are signed with Android Studio's debug keystore: `C:\Users\mf\.android\debug.keystore`. Keep a backup. On a new machine, copy it back to the same place before building. Otherwise the phone will refuse the update until the app is uninstalled, which deletes its settings.

## Trying it on the PC

Use Android Studio's emulator (Device Manager → *Medium Phone API 37*), then Run. The emulator uses the PC's internet connection, so it doesn't trip Market Data's single-IP rule while the PC apps are in use.

## Tests

```
gradlew.bat :core:test :app:testDebugUnitTest
```

## Market Data usage

Each option returned costs 1 credit (live data).

| Action | Requests | Approx. credits |
|---|---|---|
| Screen (bull puts or naked puts) | expirations (cached for the day) + one chain of out-of-the-money puts | 1 + max strikes (default 100) |
| Probability calculator | expirations + out-of-the-money puts and calls (max strikes split between them), plus up to one request per side for missing strikes | ~100–200 |

The credits remaining (from the last response) are shown at the bottom of Settings. Market Data allows one IP address at a time. Using the phone on cellular while a PC app is running, or switching between Wi-Fi and cellular mid-session, can trigger a 5-minute block. The app shows Market Data's error message when that happens.

## Calculations (and how they differ from oomwin)

The app follows oomwin's model, with these deliberate fixes:

- **Probability of profit** is exact over every price, from the strategy's short-leg IV and a lognormal distribution (5% rate, like oomwin). oomwin only sampled whole-dollar prices within ±2 standard deviations, which understated it by roughly 2–3 points.
- **Time to expiration** is measured to the 4:00 PM ET settlement, not whole days. Very short-dated trades still annualize as if they took 7 days (oomwin's rule). Trades per year is fractional (365 / DTE).
- **Margin**:
  - Bull put spread: (width − net credit) × 100.
  - Naked put: premium + max(rate × price − out-of-the-money amount, 10% × strike), per contract. The rate is 15% for broad-based index ETFs (SPY, QQQ, IWM, DIA, VOO, IVV; matches E*TRADE for SPY) and 20% otherwise. The list is in `MarginRules.kt`.
  - Contracts = how many fit in max margin. Trades that don't fit one contract are dropped.
- **Annualized return** divides by the margin actually used, not by max margin. It uses oomwin's "typical loss" assumptions (bull puts: 15% of max loss, 30% for spreads narrower than 1% of the strike; naked puts: the loss halfway in probability between breakeven and the 5% price, never counted as a gain).
- **Max profit / max loss** include commissions. Naked-put max loss is the loss at the price with a 5% chance of being reached (oomwin's rule).
- **Score** (hidden): percentile ranks weighted 80% annualized return, 10% probability, 10% profit/loss ratio. Ties share a rank. The top 50 by score are shown.
- **Probability calculator**: uses each strike's IV, from out-of-the-money puts below the price and calls above it. It is smoothed so it never decreases, linear between strikes, and dashed where it had to be extended past the last available strike.
