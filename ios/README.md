# Glz Radio for iPhone

Native SwiftUI app for iOS 17 and newer. It uses the same live station list as
Android and web.

## Install and keep it running

GitHub Actions builds an **unsigned** `GlzRadio.ipa`. You sign it with your own
Apple ID when you install it. With a free Apple ID the signature lasts 7 days.
Signing again over the installed app, with the same Apple ID, keeps presets and
recordings. Deleting the app deletes them.

- **SideStore**: renews on the iPhone itself after a one-time computer setup.
  Add this source to get new builds too:
  `https://github.com/yadielglz/glz-radio/releases/download/ios-latest/source.json`
- **Sideloadly** (Windows or Mac): download
  [`GlzRadio.ipa`](https://github.com/yadielglz/glz-radio/releases/download/ios-latest/GlzRadio.ipa),
  drop it in, and sign in.
- **Xcode** (Mac): open `GlzRadio.xcodeproj`, choose your team, and run.

On a new iPhone, turn on Settings > Privacy & Security > Developer Mode.

Both links work once this folder is on `main`. Every push there that changes the
app replaces the `ios-latest` release. Builds of other branches are under the
workflow run's artifacts.

## CarPlay

| | Free Apple ID | Paid account with Apple's CarPlay approval |
| --- | --- | --- |
| Audio, artwork, play and pause, next and previous station | Yes | Yes |
| "Hey Siri, play KQ105 on Glz Radio" | Yes | Yes |
| Glz Radio icon and station lists on the car screen | No | Yes |

iOS hides an app from the CarPlay home screen unless it is signed with
`com.apple.developer.carplay-audio`, which
[Apple grants on request](https://developer.apple.com/documentation/carplay/requesting-carplay-entitlements).
The CarPlay screens are already in the app. After approval, set the target's
**Code Signing Entitlements** build setting to `CarPlay.entitlements`.

To see them without approval, set the same build setting, run in the iOS
Simulator, and choose I/O > External Displays > CarPlay.

## Differences from Android

Not included: live rewind, scheduled recording, wake-up alarm, weather, and
adding your own stations. Recording continues in the background only while the
radio is playing.
