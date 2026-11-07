# Spaced Out

An infinite canvas for the Supernote Manta.

Status: Early development — not yet usable.

## Building

Requirements:

- JDK 21
- Android SDK 35
- NDK 27.0.12077973
- CMake 3.22.1

Clone with submodules, then build the debug APK:

```sh
git clone --recursive https://github.com/sylumer/spaced-out.git
cd spaced-out
./gradlew :app:assembleDebug
```

## Installing

On the Manta, enable Settings → Security & Privacy → Sideloading, then install over USB:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Licence

Spaced Out is released under the MIT Licence. See [LICENSE](LICENSE).

It includes [fasteink](https://github.com/mpdairy/fasteink) by mpdairy, also MIT licensed.
