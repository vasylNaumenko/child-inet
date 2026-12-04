<p align="center">
  <img src="art/icon_source.jpg" width="120" alt="Kids Internet icon">
</p>

<h1 align="center">Kids Internet</h1>

<p align="center">
  An Android app that gives your child a set amount of play time, then pauses the internet on their device
  for a break, and turns it back on by itself. It works through the parental controls of a TP-Link router
  on your home Wi‑Fi.
</p>

<p align="center">
  <img src="docs/screenshots/04-home.png" width="220" alt="Home">
  <img src="docs/screenshots/05-timers.png" width="220" alt="Playing and on a break">
  <img src="docs/screenshots/06-extend.png" width="220" alt="Extend play time">
</p>

## What it does

- **Play, then a break.** Pick how long the child may play (0–60 min) and how long the internet stays off afterwards
  (5–60 min, 15 by default). When play time ends, the internet pauses; when the break ends, it comes back on.
- **Extend** play time by +5 / +10 / +15 / +30 min while the timer is running, or end it right away.
- **One card per device.** Each TP-Link parental control profile gets its own card, so you can allow cartoons on the
  tablet and pause games on the console at the same time.
- **Works when the app is closed.** Exact alarms plus a background retry: if the phone isn't home when a timer fires,
  the app finishes the job as soon as it's back on the home Wi‑Fi. The countdown sits in the notification shade with
  quick actions (+10 min, Cancel, Turn on now).
- **Setup wizard** on first launch: router password → profiles found on the router → notifications and background
  permission.
- **10 languages:** English, Русский, Українська, Español, Deutsch, Français, Português, Italiano, Polski, Türkçe.
  Pick the app language in Android settings (Android 13+).

<p align="center">
  <img src="docs/screenshots/01-welcome.png" width="180" alt="Welcome">
  <img src="docs/screenshots/02-profiles.png" width="180" alt="Profiles step">
  <img src="docs/screenshots/03-permissions.png" width="180" alt="Permissions step">
  <img src="docs/screenshots/07-settings.png" width="180" alt="Settings">
</p>

<p align="center">
  <img src="docs/screenshots/08-notification.png" width="460" alt="Notification with countdown">
</p>

## Requirements

- A TP-Link router with the current web interface and **Parental Controls profiles** with an internet pause switch.
  See [Tested routers](#tested-routers). Other Archer models with the same web UI (the one that encrypts
  requests with RSA + AES) will likely work too.
- Android 8.0 or newer.
- The phone running the app must be on the same home network as the router.

## Tested routers

| Router | Hardware | Firmware | Result |
| --- | --- | --- | --- |
| Archer AX23 | v2 | 1.10.2 | ✅ Connects, lists profiles, pause / resume, timers |

Tried it on another model? Please
[open a router compatibility report](https://github.com/vasylNaumenko/child-inet/issues/new?template=router-report.yml),
even if it didn't work. The model, hardware version and firmware are on the router's label and in its web interface.

## Setup

1. In the router's web interface (usually http://192.168.0.1) or the TP-Link Tether app, open **Parental Controls** and
   create **one profile per device**, e.g. "Tablet" and "Console". No time limits or filters are needed. Keep the
   profile's **Internet Allowed Time** at 00:00–24:00: an empty Allowed Time blocks the internet all day, and the app
   warns when the router's schedule is blocking a profile.
2. On the child's device, make sure its Wi‑Fi MAC address doesn't rotate (iOS: *Private Wi‑Fi Address* → *Fixed* or
   *Off*), otherwise the router stops recognizing it.
3. Install the app and follow the wizard: enter the router's web interface password, check that the profiles show up,
   allow notifications and background work.

## How it works

The app talks to the router's local web API the same way the router's own web page does:

- **Login:** reads an RSA key (`/login?form=keys`) and a sequence number with a signing key (`/login?form=auth`),
  RSA-encrypts the password and sends it AES-encrypted with a signed request (`/login?form=login`).
- **Requests** are AES-128-CBC encrypted with a random key; the signature is
  `RSA(k=<aes key>&i=<aes iv>&h=md5("admin"+password)&s=<seq + data length>)` in 53-byte chunks.
- **Profiles:** `admin/smart_network?form=patrol_owner_list` (load).
- **Pause / resume:** `admin/smart_network?form=patrol_owner_block` with `owner_id` and `internet_blocked`.
- Every command is its own short session (login → request → logout), because the router allows only one administrator
  at a time. Reading the state never pushes another administrator out; a command does, so the web interface on another
  device gets logged out when the app pauses or resumes a profile.
- Timer steps run from exact alarms. If the router can't be reached (the phone isn't home), a WorkManager job retries
  when the phone is back on Wi‑Fi; errors that retrying can't fix (wrong password, removed profile) stop the timer and
  show a notification instead.

Code map:

| Path | What's there |
| --- | --- |
| `app/src/main/java/app/childinet/router/` | TP-Link client and crypto (plain JVM, unit-tested) |
| `app/src/main/java/app/childinet/control/` | Timers: pure state machine (`TimerLogic`), controller, exact alarms, receivers, retry worker, notifications |
| `app/src/main/java/app/childinet/data/` | Settings, schedules, password encrypted with Android Keystore |
| `app/src/main/java/app/childinet/ui/` | Jetpack Compose screens: wizard, home, settings |
| `art/` | Source images for the icon and the header illustration |

## Build

```bash
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # unit tests: crypto, timer logic, profile parsing
./gradlew :app:assembleRelease      # signed if keystore.properties exists (see below)
```

JDK 17 and Android SDK 35 are required.

Release signing reads `keystore.properties` in the project root (git-ignored):

```properties
storeFile=/path/to/release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

### Testing against a real router

Copy `.env.secret.example` to `.env.secret` (it's git-ignored) and fill in the router password. Then:

```bash
# read-only: login, list profiles, logout
RUN_LIVE_ROUTER_TEST=1 ./gradlew :app:testDebugUnitTest --tests '*TpLinkLiveTest.readProfiles' --rerun

# changes the router: pauses profile 0 for 20 s, then resumes it
RUN_LIVE_ROUTER_WRITE=1 LIVE_PROFILE_ID=0 LIVE_HOLD_SECONDS=20 \
  ./gradlew :app:testDebugUnitTest --tests '*TpLinkLiveTest.pauseAndResume' --rerun
```

## Limitations

- Control only from home: the phone must reach the router over the local network.
- The router only controls traffic that goes through it. Mobile data on the child's device bypasses it.
- The app talks to whatever answers at the router address. Don't run timers while the phone is on another network
  with a TP-Link router at the same address: the app would try to log in there with your password.
- Battery savers can delay timers. The wizard asks Android to exempt the app; on Xiaomi/Redmi/POCO also turn on
  *Autostart*.

## Privacy

The router password is stored only on the phone, encrypted with a key from the Android Keystore, and is sent only to
the router on your local network. The app has no analytics and no servers of its own.

## Credits

The app icon and the header illustration were generated with Grok Imagine.

This project is not affiliated with or endorsed by TP-Link. Use at your own risk.

## License

[MIT](LICENSE)
