# Bangla Lekho · বাংলা লেখো

An Android keyboard with **English**, **Bangla (Phonetic, Bijoy or alphabetical keys)**, a **suggestions bar**, **Cut/Copy/Paste** and **Bangla voice typing**, in a Bangladesh flag theme (green + red).

- Tap the **red mic** in the top-right corner -> a voice panel opens and listens.
- Speak Bangla (or switch the chip to English) -> your words are typed into whatever app you are in.
- It keeps listening until you tap the mic again, or press "কিবোর্ড" to go back to the keys.
- Tap the **flag** at the top to switch between the *Desh* (green) and *Night* themes.

## Get the APK (no Android Studio needed)

1. Create a new GitHub repository and upload everything in this folder (keep the `.github` folder).
2. Open the **Actions** tab -> "Build APK" runs by itself (about 3-5 minutes).
3. Open the finished run -> download **Bangla-Lekho-APK** (a zip) -> unzip -> `app-debug.apk`.
4. Copy the APK to your phone and install it (allow "Install unknown apps" when asked).

If the build fails, open the failed run, copy the red error lines and send them to me.

## First run on the phone

Open the **Bangla Lekho** app and follow the 3 steps: turn the keyboard on -> switch to it -> allow the microphone.
Then type in the box at the bottom to test.

## Bangla typing: three layouts
Tap the language chip in the top strip (e.g. "বাংলা · ফোনেটিক") to switch; the choice is remembered.

| Layout | How it works |
|---|---|
| **Phonetic** (default) | Type English letters: `ami` -> আমি, `bangla` -> বাংলা, `prem` -> প্রেম. Capitals are heavy sounds (`T` ট, `D` ড, `N` ণ), `O` gives ো, `rr` before a consonant is the reph (`korrmo` -> কর্ম), `r`/`y`/`w` after a consonant make ্র ্য ্ব. Space commits the first suggestion. |
| **Bijoy** | Bijoy (UniJoy) letter positions with Shift for the second letter on each key. Vowel signs are typed after the consonant. For আ ই উ... type অ (Shift+F) then the sign. ে then া joins into ো. Shift+number row: ! @ # ৳ % ৎ ঁ ঃ ( ) |
| **বর্ণমালা** | The original alphabetical keys (ক খ গ ...), with a vowel page. |

Other pages: English (QWERTY), numbers + symbols (`?123` / `১২৩`).
To write a conjunct such as **ক্ষ** on the alphabetical keys: ক -> `◌্` -> ষ.

## Suggestions bar and clipboard
- While typing phonetically the bar shows word choices; the first one is what Space types. Tap another to use it.
- On Bijoy / alphabetical keys it suggests words that continue the word you are typing.
- When there is nothing to suggest, the bar shows **Select all · Cut · Copy · Paste**.
- Add words by adding lines to `app/src/main/assets/bn_words.txt` (most common first).

## Voice typing notes

- It uses the phone's own Google speech service, so it needs **internet** and the **Google app** installed.
- Some phones play a small beep each time listening restarts. That is the system, not the keyboard.
- Voice is switched off inside password fields on purpose.

## Where things live (for learning)

| File | What it does |
|---|---|
| `ShobdoIME.kt` | The keyboard service: puts text into the app, phonetic composing, Bijoy rules, clipboard, voice |
| `KeyboardView.kt` | Draws the strip (title, language chip, mic), suggestions/clipboard bar, keys and voice panel |
| `Layouts.kt` | The key rows for every page (Phonetic, Bijoy, alphabetical, English, symbols) |
| `Phonetic.kt` | English letters -> Bangla (no Android code) |
| `Suggest.kt` | Word list matching for the suggestions bar (no Android code) |
| `VoiceController.kt` | Speech-to-text (SpeechRecognizer, bn-BD) with auto-restart |
| `KbTheme.kt` | Colours. Change the green/red here |
| `MainActivity.kt` / `PermissionActivity.kt` | Setup screen / mic permission |

## Ideas for next steps
- Long-press for extra characters
- Learn the words you type
- Probhat layout
- A floating mic bubble that works with any keyboard
