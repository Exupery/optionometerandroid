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

The release build is the one to use day to day. It is minified, much smoother than a debug build, and still signed with the same key, so release and debug builds can replace each other.

### One-time phone setup (Samsung Galaxy)

1. Settings → About phone → Software information → tap **Build number** 7 times to enable Developer options.
2. Settings → Developer options → turn on **USB debugging**. Or turn on **Wireless debugging** and pair from Android Studio: Device Manager → Pair devices using Wi-Fi.

### Install or update

- **Android Studio:** File → Open → this folder. In the **Build Variants** panel, set `app` to `release`, select the phone, and click Run.
- **Command line (Windows):** connect the phone, then run `gradlew.bat installRelease`.
- **Without a cable:** run `gradlew.bat assembleRelease`, copy `app\build\outputs\apk\release\app-release.apk` to the phone (e.g. Dropbox), and tap it to install.

Updates use the same steps. Android upgrades the app in place and keeps its settings, as long as the app ID (`com.optionometer.android`) and the signing key stay the same.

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
