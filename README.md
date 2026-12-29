# BlockPulse

BlockPulse is an Android app for monitoring a Minecraft server over SSH. Configure one or more server profiles, select an SSH private key, and run a remote status script to see who is online.

## Features

- Multiple saved Minecraft server profiles
- SSH connection testing with host-key pinning (TOFU)
- Local SSH private-key import or paste
- Optional encrypted key passphrase storage
- Remote player-status script execution
- Support for common plain-text, JSON, vanilla, and Paper/Spigot output formats
- Server-offline detection
- Raw script output display
- Responsive Jetpack Compose interface

## Requirements

- Android 7.0 (API 24) or newer
- Android Studio with a JDK 17-compatible toolchain
- An SSH-accessible Minecraft server
- A private SSH key authorized on the server
- A remote script that reports player status

## Build and run

1. Open the repository in Android Studio.
2. Let Gradle synchronize the project.
3. Select an emulator or Android device running API 24 or newer.
4. Build and run the `app` configuration.

From the command line:

```bash
./gradlew assembleDebug
```

Install the generated APK:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Configure a server

Open **Settings** and enter:

- **Server name:** a label for the saved profile
- **Server IP address or host:** the SSH endpoint
- **Port:** the SSH port, defaulting to `22`
- **SSH username:** the account used to connect
- **Local private key:** browse for a key or paste key contents
- **Key passphrase:** optionally, if the private key is encrypted
- **Script path:** the directory containing the status script
- **Script name:** the executable script filename

Use **Test Connection** to verify SSH access and trust the server host key. Then use **Save Settings** and return to **Status**.

## Remote script

The configured path and name are combined and executed over SSH. For example:

```text
Script path: /home/minecraft/scripts
Script name: who_online.sh
```

The app attempts to execute:

```bash
'/home/minecraft/scripts/who_online.sh'
```

Your script should print player status to standard output. Supported output includes:

```text
There are 3 of a max of 20 players online: Steve, Alex, Notch
[21:30:17] 2 player(s) online: Steve, Alex
Players online: Steve, Alex
No players online
["Steve", "Alex"]
{"players":["Steve","Alex"],"online":2,"max":20}
```

To report that the Minecraft server is stopped, the script can include text such as:

```text
Minecraft server is NOT running.
```

## Security

- Private key contents are encrypted locally with an AES-256-GCM key managed by Android Keystore.
- Optional key passphrases are encrypted with the same mechanism.
- SSH host fingerprints use Trust-On-First-Use (TOFU) and are pinned per server profile.
- Script paths and names are validated to reduce shell-injection and traversal risks.
- Key and connection settings remain on the device.

## Testing

Run the local unit and Robolectric tests:

```bash
./gradlew testDebugUnitTest
```

The test suite covers command sanitization, player-output parsing, server-offline detection, and server-profile serialization.

## Technology

- Kotlin
- Jetpack Compose and Material 3
- AndroidX Lifecycle and DataStore
- JSch SSH
- Bouncy Castle
- Gradle Kotlin DSL
