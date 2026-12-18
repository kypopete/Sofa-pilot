# Sofa Pilot

One Android remote for an LG webOS TV and a Denon AV receiver, over your home Wi-Fi.

- **Scenes**: one tap powers both on and switches each to the right input (e.g. "Xbox": TV to HDMI 2, Denon to GAME, volume 40).
- **Volume**: big +/− buttons (hold to ramp), a slider, mute, live level from the receiver.
- **Denon**: power, sources.
- **TV**: power on (Wake-on-LAN) and off, d-pad, back/home, play/pause, inputs and apps.

Nothing about your home is in the code. IP addresses, the TV's MAC and its pairing key are typed in or saved on the phone.

## Getting the APK

Every push to `main` builds an APK on GitHub Actions. Open the **Actions** tab, pick the latest run, and download **SofaPilot-apk** at the bottom. Unzip it and install `SofaPilot.apk` on your phone (allow installs from unknown sources when asked).

## First run

1. Open Sofa Pilot, go to **Settings** and tap **Find on network**. It looks for the TV and the Denon and fills in their addresses. If it misses one, type the address from your router's device list.
2. Reserve both addresses in your router (DHCP reservation by MAC address) so they never change.
3. With the TV on, the TV shows a pairing prompt. Accept it once.
4. The TV's MAC address fills in automatically, so **TV on** works next time.

### TV settings (LG C8 / webOS 4)

- **Settings → General → Mobile TV On → Turn on via Wi-Fi**: on (needed to power the TV on from the phone).
- **Settings → General → Quick Start+**: on (helps the TV wake on the network).

### Denon

- **Setup → Network → Network Control**: **Always On**, so it answers while in standby.
- Older Denons accept one control connection at a time. If another app holds it, Sofa Pilot can't connect.

## Building locally

Open the folder in Android Studio and run, or `./gradlew assembleDebug`.

`app/debug.keystore` is a throwaway debug key so local and GitHub builds are signed the same and update over each other. It is not a release key.
