# AZ100 EQ

An Android app for **Technics EAH-AZ100** earbuds that lets you build your own equaliser, with up to 15 bands, and
store it on the earbuds. Your sound then plays everywhere, in every app, even when AZ100 EQ isn't running.

The Technics app gives you a 9-band slider EQ. AZ100 EQ uses the same custom sound slots on the earbuds, but lets
you shape them freely: pick each band's frequency, boost or cut, and width, see the curve as you go, and hear
changes live before you save.

> **Not an official app.** AZ100 EQ is an independent project. It is not made by, endorsed by or connected with
> Panasonic or Technics. "Technics" and "EAH-AZ100" are used only to say which earbuds it works with.

<p>
  <img src="docs/screenshots/home.png" width="240" alt="Home: battery, noise control, sounds and genres">
  <img src="docs/screenshots/equaliser.png" width="240" alt="Equaliser: favourites, genres and Technics sounds">
  <img src="docs/screenshots/editor.png" width="240" alt="The band editor">
</p>

## What it does

- **Home**: battery for each earbud and the case, noise control (off, noise cancelling, ambient), and one tap to
  switch between your two favourites, twelve genres and the six Technics sounds.
- **Your own EQs**: a band editor with a live curve. Use the sliders and −/+ buttons for exact values, or turn on
  *Settings → Editor → Drag bands on the graph* to drag the dots. Peak, low-shelf and high-shelf bands; up to 15
  of them.
- **Live preview**: hear every change on your earbuds as you make it, before anything is stored.
- **Favourites**: store your EQs in the earbuds' Custom 1 and Custom 2 slots. They stay on the earbuds and work
  with any phone or app.
- **Genres**: Rock, Pop, Jazz, Classical, House, Hip-hop, R&B, 80s, Acoustic, Ballads, Radio and Podcast, ready to
  play. You can edit any of them or replace one with your own file.
- **Import**: AZ100 EQ preset files (`.toml`) and **AutoEQ / Equalizer APO** parametric EQ files
  (`ParametricEQ.txt`), so you can use a headphone correction curve straight away.
- **Share and back up**: share a preset, save a copy anywhere, or export your whole library.
- **Quick Settings tiles**: switch favourites or noise control from the pull-down panel.
- **Safety checks**: the editor warns before a curve would clip and offers a one-tap fix (keep the loudest point
  at −1 dB). The app also warns when the phone streams in a way that makes a preset play too loud (see
  [Sample rates](#sample-rates-and-band-limits)).

<p>
  <img src="docs/screenshots/preset.png" width="240" alt="A preset with Edit, Preview and Save to">
  <img src="docs/screenshots/home-dark.png" width="240" alt="Home in dark mode">
</p>

## What you need

- Technics **EAH-AZ100** earbuds, paired with your phone in Android's Bluetooth settings.
- An Android phone with **Android 13 or newer**.
- Tested with earbud firmware **JNZ1ZE 1.040**. Other versions may work; see [Firmware updates](#firmware-updates).

## Install

1. On your phone, open the [Releases](../../releases) page and download the latest `AZ100-EQ-x.y.apk`.
2. Open the downloaded file. Android asks you to allow installs from your browser or file manager: allow it for
   this install.
3. Open **AZ100 EQ** and allow **Nearby devices** (Bluetooth) when asked. That's how the app talks to your
   earbuds. It doesn't use the internet at all.

To update, install the newer APK over the old one. Your presets and favourites are kept.

## First steps

1. **Put both earbuds in your ears.** Saving to the earbuds needs both of them: one earbud passes the EQ on to
   the other.
2. **Close the Technics app.** Only one app at a time can control the earbuds. If AZ100 EQ says it can't connect,
   open *Settings → Apps → Technics Audio Connect → Force stop*, then tap **Connect** in AZ100 EQ.
3. On **Home**, tap a sound or a genre to play it.
4. On **Equaliser**, tap **+** next to *Presets* to start a new EQ, or open one of the starter presets (Balanced,
   Rock, Vocal) and tap **Edit**.
5. In the editor, tap the **headphones** chip to hear your changes live. It glows green while live preview is on.
6. Tap **Save** to keep the preset in the app (it glows red while you have unsaved changes). Then, in the preset's
   row on the Equaliser page, tap **Save to → Custom 1** or **Custom 2** to store it on the earbuds.

Your favourites now play from the earbuds' own memory, in every app, with or without AZ100 EQ.

### Using an AutoEQ curve

[AutoEQ](https://github.com/jaakkopasanen/AutoEq) publishes correction curves for many headphones. Download the
`ParametricEQ.txt` file for your earbuds, then either:

- on the Equaliser page, tap **⋮ → Import…** next to *Presets*, or
- in the editor, tap **⋮ → Import from a file…** to load it into the preset you're editing. If the file has more
  bands than the earbuds allow, the editor offers to fit it to fewer bands and shows how close the result is.

### Fixing one problem area

The Technics app's 9 sliders sit at fixed frequencies, so they can only turn whole regions up or down. In AZ100 EQ
you can add a band right where a problem is, such as a harsh peak around 6–8 kHz or a boomy spot around 150 Hz.
Use a narrow peak band (a high Q) to cut just that spot and leave the rest of the sound alone. Turn on live preview
while you move it: when you land on the problem frequency, it's easy to hear.

### Tuning with an AI assistant

Presets are plain text, so an AI chat assistant can work out the numbers from a description of what you hear:

1. Tap **Share** in a preset's row and send the file to your AI chat app (or attach your AutoEQ file).
2. Describe what you'd like to change, e.g. *"the vocals sound a bit harsh and the bass is boomy"*.
3. Save the reply as a file and, in the editor, tap **⋮ → Import from a file…**. Listen with live preview and
   compare it with what you had.

AI-written boosts often push the curve above 0 dB. If the editor warns that the curve would clip, tap **Fix**.

## How favourites and genres share the earbuds

The earbuds have three custom slots:

| Slot     | Used for                                                          |
|----------|-------------------------------------------------------------------|
| Custom 1 | Your favourite                                                    |
| Custom 2 | Your favourite                                                    |
| Custom 3 | The genre you picked on Home (it's stored there when you pick it) |

Picking a new genre takes a few seconds while it's stored on the earbuds.

## Sample rates and band limits

The earbuds keep a separate copy of each EQ for each audio sample rate, and how many bands fit depends on which
rates a preset includes:

| Rates in the preset     | Bands | Notes                                    |
|-------------------------|-------|------------------------------------------|
| 48 + 44.1 kHz (default) | 15    | Right for AAC and SBC, so most phones    |
| 48 + 96 + 44.1 kHz      | 13    | Adds LDAC at 96 kHz                      |
| All four rates          | 9     | Like the Technics app's sliders          |

Change it in the editor under **⋮ → Sample rates…**. If your phone streams **LDAC at 96 kHz** and a preset has
96 kHz filters with many bands, the earbuds can play it too loud. The app warns you and offers a 48 + 44.1 kHz
version.

## Firmware updates

The limits above were measured on firmware JNZ1ZE 1.040, and a Technics firmware update could change how the custom
slots behave. AZ100 EQ can remind you to check your favourites after an update: on **Settings → Firmware**, allow
notification access (the app only reads the Technics app's update notices). After an update it compares your slots
with how they were and offers to re-save them.

AZ100 EQ never updates firmware and never changes the six Technics sounds.

## Troubleshooting

| Problem | What to do |
|---------|------------|
| "Couldn't open the earbuds' control channel" | Force-stop the Technics app (see [First steps](#first-steps)), then tap **Connect**. |
| "Put both earbuds in to save" | Put both earbuds in. If one was in the case, wait a few seconds after taking it out. |
| A battery ring is grey | That earbud isn't reachable right now (it's in the case, or out of range). |
| A preset sounds too loud or harsh on LDAC | Use the 48 + 44.1 kHz version the app offers, or switch the phone to AAC in its Bluetooth settings. |
| I want the Technics app's EQ back | Set the custom EQ in the Technics app; it overwrites the same slots. |

The app keeps a log of what it sends: **Settings → About → Show log**. Please include it if you report a problem.

## Preset file format

Presets are plain text (TOML), easy to read, edit and share:

```toml
# made in the AZ100 EQ app
master_gain_db = -5.9

[[band]]
type = "low_shelf"   # peak | low_shelf | high_shelf
freq = 110           # Hz
gain = -3.6          # dB
q = 0.69

[[band]]
type = "peak"
freq = 2800
gain = 4.9
q = 1.2
```

An optional `rates = [48000, 44100]` line picks the sample rates (see above).

## Building from source

You need JDK 17 and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is in `app/build/outputs/apk/debug/`. The starter presets live in `presets/` and are copied into the
app at build time; `testdata/` holds the EQ files the tests check against.

For a signed release build, create `keystore.properties` next to `settings.gradle.kts` (it's git-ignored):

```properties
storeFile=/path/to/your-release-key.jks
storePassword=…
keyAlias=…
keyPassword=…
```

then run `./gradlew assembleRelease`.

## Disclaimer

AZ100 EQ writes to your earbuds with the same commands the Technics app uses for its custom EQ. It only changes the
three custom EQ slots, which the Technics app can always overwrite. It has been used on the developer's own earbuds
without problems, but you use it at your own risk.

## Licence

See [LICENSE](LICENSE).
