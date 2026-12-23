# GroupRide

A floating panel that sits on top of Google Maps navigation and shows, for every rider in your group:

- how far ahead ▲ or behind ▼ they are, **measured along the road** and in **minutes** (race-style: "Arun passed this spot 4 min ago")
- their speed, **STOPPED** for how long, or "last update X ago" if they lost signal
- an optional **live mini-map** (MAP button) with everyone's dots
- **music controls** (previous / play-pause / next + song name) for Spotify and YouTube Music
- **quick messages** to the whole group (Petrol break, Tea break, Wait for me, Need help…): everyone gets a banner, a notification and a spoken announcement
- **one-tap calls** to riders (link each rider to a phone contact once) and to **favourites** (Home, Dad…)
- a **regroup point**: one tap sets it at your spot (or pick a place); everyone sees it, hears it, and can tap **Go** to navigate there
- each rider's **phone battery** (with a spoken warning at 15%)
- a **live link** anyone can open in a browser to follow the ride on a map (view only, no app needed)
- spoken alerts: "Priya has stopped" or "Arun is 6 kilometres ahead"

Turn-by-turn navigation is still Google Maps (two-wheeler mode). GroupRide just floats on top of it.

## Install (each rider, about 5 minutes; do it before the ride, on Wi-Fi)

1. On each phone, open **https://github.com/sonu-simon/groupride/releases/latest/download/GroupRide.apk**
   (or send `GroupRide.apk` on WhatsApp as a *document*).
2. Open the downloaded file. If Android asks, allow **"Install unknown apps"** for WhatsApp/Files, then tap **Install**.
   If Play Protect warns about an unknown app, tap **More details → Install anyway**.
3. Open **GroupRide** and go through the **Setup (one time)** list. Tap **Allow** on each:
   - **Location**: choose *While using the app* → *Precise*
   - **Display over other apps**: turn on for GroupRide (this is the floating panel)
   - **Notification access (music)**: turn on GroupRide music controls.
     If Android says **"Restricted setting"**: tap **App info** → **⋮** (top right) → **Allow restricted settings**, then try again.
   - **No battery restrictions**: Allow
   - **Notifications**: Allow
   - **Phone calls**: Allow (for one-tap calls; otherwise the dialer opens)
4. On Xiaomi / Redmi / POCO / Realme / Oppo / Vivo phones also:
   Settings → Apps → GroupRide → **Battery: No restrictions**, **Autostart: on**,
   and **"Display pop-up windows while running in background": on** (Xiaomi).
   Lock GroupRide in the recent-apps screen (long-press its card → lock) so it isn't killed.

## On the day

1. One person taps **New** next to Trip code, then **Share** to send the code to the group.
2. Everyone enters **the same trip code**, types their name, and taps **Start ride**.
3. (Optional) One person searches the destination (e.g. *Bangalore*) and taps a result. It's shared with
   everyone, and it keeps the gaps accurate even after long signal loss.
4. Tap **Navigate in Google Maps (two-wheeler)**. The panel floats over the map.
5. (Optional) Tap **Share live link (view only)** and send it to family or friends. They open it in any browser and
   see everyone on a map with km to go, ETA, stops, battery and your quick messages. They can't join or send anything.

Using the panel:
- Drag it by its top bar. **—** shrinks it to a small bubble; tap the bubble to open it again.
- The top-left word shows the connection: **LIVE**, **NO GPS** or **OFFLINE**.
- **Message** sends a quick message to everyone. **Call** shows call buttons for riders and favourites.
- **Map** shows or hides the mini-map. It zooms to fit everyone; pinch or drag to look around, and it re-centres after 20 s.
- Tap the yellow message banner to dismiss it.
- **Message → Regroup here** sets a regroup point at your spot; **Clear regroup** removes it. The regroup row shows
  how far you are from it and a **Go** button that starts Google Maps navigation there (start your main navigation again afterwards).
- In the app, tap a rider to call them, link them to a contact, navigate to them, or remove them from the list.
- The panel hides while GroupRide's own screen is open.
- Tap the song name to open the music app. Tap **Spotify ⇄ / YT Music ⇄** to switch players when both are open.
- To stop sharing, tap **Stop ride** in the app or in the notification.

## Good to know

- Keep the phone on the charger: GPS + screen + data uses battery quickly.
- Data use is small (about 5–6 MB/hour, since everything goes through three servers).
- The free relay server is public, but everything is **encrypted with your trip code**, so only people with the code
  can see positions. Use a new code for each trip.
- The app connects to three independent servers at once (HiveMQ, EMQX and shiftr.io on port 443), so a network that blocks one still works.
  If it still says "No connection to servers", try a friend's hotspot and turn off any VPN or Private DNS.
- Phone numbers you link stay on your phone; they are never sent to the servers.
- How gaps are measured: if someone is on the road another rider already covered, the gap is exact (along that
  rider's actual path). Otherwise it uses the planned route (shown with **~**), or straight-line distance (**↔**).

## Build from source

Needs JDK 17 and the Android SDK (platform 34). Put `sdk.dir=/path/to/android/sdk` in `local.properties`.

- `app/`: the Android app (Java, no AndroidX). Location sharing goes over encrypted MQTT to three public relays at once.
- `docs/`: the view-only live page (served by GitHub Pages). It decrypts the riders' watch channel in the browser.

```bash
export JAVA_HOME=/path/to/jdk-17
./gradlew testDebugUnitTest assembleDebug     # APK → app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest -Dlive=true       # also round-trips a message through the real server
```
