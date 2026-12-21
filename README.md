# শব্দ কিবোর্ড · Shobdo Keyboard

An Android keyboard with **English**, **বাংলা** and **Bangla voice typing**, in a Bangladesh flag theme (green + red).

- Tap the **red mic key** on any keyboard page -> a voice panel opens and listens.
- Speak Bangla (or switch the chip to English) -> your words are typed into whatever app you are in.
- It keeps listening until you tap the mic again, or press "কিবোর্ড" to go back to the keys.
- Tap the **flag** at the top to switch between the *Desh* (green) and *Night* themes.

## Get the APK (no Android Studio needed)

1. Create a new GitHub repository and upload everything in this folder (keep the `.github` folder).
2. Open the **Actions** tab -> "Build APK" runs by itself (about 3-5 minutes).
3. Open the finished run -> download **Shobdo-Keyboard-APK** (a zip) -> unzip -> `app-debug.apk`.
4. Copy the APK to your phone and install it (allow "Install unknown apps" when asked).

If the build fails, open the failed run, copy the red error lines and send them to me.

## First run on the phone

Open the **Shobdo Keyboard** app and follow the 3 steps: turn the keyboard on -> switch to it -> allow the microphone.
Then type in the box at the bottom to test.

## Keyboard layout

| Page | How to reach it |
|---|---|
| English (QWERTY, shift, double-tap shift = caps lock) | globe key "EN" / "বা" |
| Bangla consonants (ক খ গ ...) | default Bangla page |
| Bangla vowels + vowel signs (া ি ী ...) | key "স্বর" on the consonant page |
| Numbers + symbols (English and Bangla digits, ৳) | key "?123" / "১২৩" |

To write a conjunct such as **ক্ষ**: ক -> `◌্` (hasanta key) -> ষ.

## Voice typing notes

- It uses the phone's own Google speech service, so it needs **internet** and the **Google app** installed.
- Some phones play a small beep each time listening restarts. That is the system, not the keyboard.
- Voice is switched off inside password fields on purpose.

## Where things live (for learning)

| File | What it does |
|---|---|
| `ShobdoIME.kt` | The keyboard service: puts text into the app, handles Enter/Backspace, starts voice |
| `KeyboardView.kt` | Draws the keys, top strip, theme, and the voice panel |
| `Layouts.kt` | The key rows for every page. Edit this to change the layout |
| `VoiceController.kt` | Speech-to-text (SpeechRecognizer, bn-BD) with auto-restart |
| `KbTheme.kt` | Colours. Change the green/red here |
| `MainActivity.kt` | The setup screen |
| `PermissionActivity.kt` | Invisible screen that asks for the mic permission |

## Ideas for next steps

- Phonetic Bangla typing (type "ami" -> আমি), like Avro
- Word suggestions strip
- Long-press for extra characters
- A floating mic bubble that works with any keyboard
