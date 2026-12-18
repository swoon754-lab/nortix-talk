# Nortix Talk (Android)

Serverless end-to-end encrypted messenger over Tor, Bluetooth & Wi-Fi LAN Mesh (`com.mnm.app`). Licensed under **GPL-3.0-only** (`LICENSE`).

## Build from source
```bash
./gradlew assembleRelease
```
Android Studio: File → Open → this folder → wait for Gradle Sync → Build → Generate Signed App Bundle / APK.

Media: attach photo (up to 10) or video, then only two buttons — Send and Edit. Edit opens crop/text for photos and trim for video.

## 1.19
- New look: animated transitions, rounded dialogs, press animations, gradient avatars/buttons, Telegram-style bubbles (tail on last bubble of a group), smooth vector icons.
- Swipe a message left to reply. Reply to text with a photo/voice/file and to a photo with text; quotes show a thumbnail and jump to the original.
- Mic/send button morphs depending on whether the field has text.
- Last seen: Settings → Privacy → "Show last seen". If off, everybody shows "last seen recently" for you and you for them; if on, exact times both ways.
- Calls: Opus FEC + tuned bitrate, 720p30 video, DSCP, more public STUN servers, friendly connection-quality indicator (tap it for technical details).

## 1.20
- **Contacts** button on the main screen (list of all saved contacts, search, rename, delete contact).
- Deleting a chat only clears the history: the contact stays in Contacts, you can write again. A new message from that person brings the chat back.

## 1.21
- Music removed (player, "Nortix Музика" channel, "My music").
- **Active sessions** moved to Settings → Privacy (Telegram style): this device, "Terminate all other sessions", new logins to approve or reject, tap a session to end it.

## 1.24
- **Video calls fixed.** The video offer was bigger than the ~4 KB limit of the signalling servers (ntfy), so it never arrived while the tiny "hang up" did. Big call SDPs are now compressed and sent in small encrypted pieces, and reassembled on the other side.
- **Both dial each other at the same time:** the call connects by itself (lower ID stays the caller, the other phone answers without ringing) instead of both ringing forever.
- Voice -> video upgrade works from either side (the other phone switches to the video screen and asks for the camera). One shared EGL context for camera + renderers (no black picture after an upgrade).

## Security fixes (MobSF report)
- PBKDF2 now always uses HMAC-SHA256 (new `Kdf.java`); the SHA-1 fallback for Android 7.x is gone. This also makes backup files portable between old and new phones.
- Removed `Log.e` that wrote call audio errors to logcat.
- New `LanMesh.java`: phones on the same Wi-Fi / Ethernet / hotspot find each other (UDP beacons on port 8990) and link over TCP (port 8989) without any internet. Uses the same Mesh toggle in settings.

## 1.25
- **Small call window (Picture-in-Picture).** During a call press the arrow at the top-left, press Back, or go Home: the call shrinks to a small floating window in the bottom-right corner over the chat / home screen / other apps. Tap it to return, its button hangs up. Voice calls show the avatar, video calls show the picture.
- **Calls keep running in the background**: the ongoing-call notification now has a "Hang up" button (call style + status-bar chip on Android 12+).
- **Incoming call on a sleeping / locked phone**: full-screen call screen over the lock screen that wakes the display, Answer / Decline buttons in the notification, and the phone now rings from a background ringer (nothing depended on the call screen opening any more). The call screen is not hidden behind the app passcode. An unanswered call is logged as missed and the caller is told, even if the screen never opened. Android 14 "full-screen notifications" and "no battery restrictions" are requested politely (once a day) until allowed.
- **Encrypted TCP link on the local network (`SecureLink`)**: ephemeral P-256 ECDH on every link, HKDF-SHA256 keys per direction, AES-256-GCM frames with counter nonces (replay / reorder / tamper = link closed), key confirmation, forward secrecy. Recipient ids and TTL are no longer visible to others on the Wi-Fi. Both phones must be on 1.25 to link over Wi-Fi (plain-text links are refused).
- **TCP hardening/tuning**: TCP_NODELAY, handshake timeout, handshakes on their own threads, max 24 links / 8 half-open handshakes, reusable server socket.
- **Message length hiding**: every message is padded to a multiple of 256 bytes before it is encrypted (older versions ignore the padding field).


## 1.26
- Security hardening: APK Signature Scheme v2, network & storage hardening, `minSdk 26`.
- Fastlane metadata (`en-US`, `uk`) and unsigned reproducible F-Droid release build support.
