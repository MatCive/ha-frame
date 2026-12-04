# HA Frame – Beta testing guide

🇮🇹 [Versione italiana](TESTING.it.md)

Thanks for helping test **HA Frame**! It turns an Android tablet into a **digital photo frame** that opens
your **Home Assistant** dashboard with a tap.

> HA Frame is a personal project, not affiliated with the Home Assistant project.
> Everything stays on your network: no cloud, no accounts, no tracking.

![Overview](docs/screenshots/01_overview.png)

## What you need

- An Android tablet with **Android 6.0 or newer** (it should also run on phones, but it is designed for tablets)
- A Home Assistant server on the same network (the photo frame works even without it)
- A few minutes to try it and tell us what you think

## 1. Install

1. **On the tablet**, open this page and download the latest APK:
   **➡️ [Latest release](https://github.com/MatCive/ha-frame/releases/latest)** → `HAFrame-x.y.z.apk`
2. Open the downloaded file. Android will ask to allow installing apps from this source:
   - **Android 6–7**: *Settings → Security → Unknown sources* → on
   - **Android 8 and newer**: allow *Install unknown apps* for your browser (or file manager) when asked
3. Tap **Install**.

> Already using Fully Kiosk, Kiosk Browser or similar as your Home screen? No problem: HA Frame can open
> your dashboard with them (*Settings → Home Assistant → On tap open with*).

## 2. First setup (2 minutes)

1. Open **HA Frame**. The setup wizard looks for Home Assistant on your network: pick it from the list,
   or type its address (just the IP is enough, e.g. `192.168.1.10`) and tap **Test connection**.
2. Step 2 shows a **QR code** and the **upload PIN**. Scan the QR code with your phone (same Wi‑Fi),
   enter the PIN and upload a few photos.
3. Tap **Start**. Photos start sliding.

On the frame:
- **tap** → Home Assistant dashboard (it comes back to the photos after 2 minutes of inactivity)
- **swipe** left/right → next/previous photo
- **long press** (about 1 second) → settings

## 3. Recommended settings

- *Settings → Digital frame → Home Assistant between photos*: every N photos the dashboard is shown for a few seconds
- *Settings → Schedule → Device administrator*: allows turning the screen off at the scheduled times
- *Android settings → Security → Screen lock*: **None**, so the screen wakes straight to the photos
- *Settings → System → Set as Home screen*: HA Frame starts by itself and works as a kiosk
- *Settings → Screen brightness*: follow ambient light (light sensor, camera or a Home Assistant sensor)
- *Settings → Battery*: keep the battery between 40% and 80% using a smart plug in Home Assistant

## 4. What to test

Anything you like! These are especially useful:

- [ ] Installation and setup on **your tablet model / Android version**
- [ ] Home Assistant found automatically? Dashboard opens and displays correctly?
- [ ] Uploading photos from your phone (QR code + PIN), large photos, many photos at once
- [ ] Slideshow: transitions, portrait/landscape photos, clock and date
- [ ] Weekly schedules (photos and screen on/off, several windows per day)
- [ ] Screen off/on at the scheduled times (with device administrator enabled)
- [ ] Brightness following the room light
- [ ] Charging with a smart plug (if you have one)
- [ ] Taps and long press with your charger connected (if the long press doesn't work: tap → Home Assistant → gear at the bottom left)
- [ ] Home Assistant between photos (*Settings → Digital frame*)
- [ ] Settings and guided setup from the tablet web page (*Settings* section, requires the administration PIN)
- [ ] Automatic updates (you'll get them during the beta) and the *What's new* window after each update

## 5. Report a problem or an idea

- **GitHub**: [open an issue](https://github.com/MatCive/ha-frame/issues/new/choose) (a short form guides you)
- **No GitHub account?** Reply to the post or send a message to the author on Facebook

Please include: **tablet model**, **Android version**, **HA Frame version** (*Settings → About*) and,
for bugs, the **diagnostic log**:

1. *Settings → Diagnostics and log → Log detail* → **Everything**, then reproduce the problem;
2. *Settings → Diagnostics and log* → **Upload the log for support** and pass the code shown (e.g. `K7F2-9QXM`)
   on to the author; if the item is missing, **Send the log**: choose e-mail, Telegram, Drive… and send it to the author.

   Alternatively, on a computer or phone open the tablet page (the address under the QR code, e.g.
   `http://192.168.1.50:8080`), enter the PIN and tap **Download diagnostic log** (requires the administration PIN, if you set one).

The log contains only HA Frame's own messages and device information: no photos, no passwords, and no personal
data (addresses, host and entity names, e-mails, tokens, keys, PINs and photo names are masked automatically).
Look through it before sharing if you like.

## 6. Updates

HA Frame checks for new versions every 6 hours and installs them; the frame restarts by itself.
Unless the app is set up as *device owner* (see [UPDATES.md](UPDATES.md)), Android asks for a confirmation:
a banner **“Update available · tap to install”** appears on the frame.
You can also check by hand: *Settings → Updates → Check for updates*.

## 7. Uninstall

*Android settings → Apps → HA Frame → Uninstall*. If you enabled it as device administrator, first
disable it in *Settings → Security → Device administrators*.

Thank you! 🙏
