# BedrockNative

Decompiled sources of `bedrocknative-0.1.0.jar`, a Fabric mod that makes Minecraft
Java speak the Bedrock protocol natively (RakNet / NetherNet) with Bedrock mechanics.

Recovered with [Vineflower](https://github.com/Vineflower/vineflower) for
reverse-engineering and security analysis.

## Local Bedrock resource packs

Place a trusted `.mcpack`, `.zip`, or unpacked folder with `manifest.json` in
`bedrock-resourcepacks` inside the Minecraft instance directory (next to `mods`).
Open **Options → Bedrock Packs** from the main menu or pause menu. Use
**Open folder** and **Refresh** to add files. Click a pack to toggle it, use
the arrows to move it, then choose **Done**. The highest enabled pack wins.
Cancel or Escape discards changes. Reconnect to apply the selection on any
Bedrock server. All packs start enabled in filename order until the first
save. After that, new packs start disabled. Local files override server resources,
then the built-in assets provide the defaults. Accept server packs for any
assets your own pack does not include. Behavior packs and scripts are not run.

## Layout (Fabric Loom)

| Path | Contents |
|------|----------|
| `src/main/java/net/bedrocknative` | Decompiled Java sources (~1000 files) |
| `src/main/resources/assets/bedrocknative/mappings` | Bedrock/Java data mappings (incl. Geyser) |
| `src/main/resources/*.json`, `*.mixins.json`, `*.accesswidener` | Mod and mixin configuration |
| `src/main/resources/bedrocknative/base/bedrock-samples.txt` | Index of Mojang assets to fetch (see below) |

## Building

```bash
./gradlew build          # fetches Mojang assets, then builds
./gradlew build -PbaseBundle=off   # build without the bundled base archive
```

Use JDK 25. The build targets Minecraft Java 26.3 with Fabric and resolves the
protocol and transport libraries from Maven. No original mod jar is required.
Bedrock 1.26.70 (protocol 2259) is the default. The 2193 and 2225 codecs remain
available for older servers. The jar includes the NetherNet native library for
the build host (macOS, Windows or glibc Linux on x86-64 or ARM64). Build with
the base bundle enabled for the default skin.

### Local connection test

Start a disposable Falcon 1.26.70 server using NetherNet on port 19132 with
`allow-unofficial-clients=true` and `online-mode=false` on a trusted network.
Run `./gradlew runClient -PlocalConnectTest` with a graphical session. The client
uses an offline test identity, rejects and then accepts the local server key,
joins 127.0.0.1, walks, sends a test chat message, and reconnects. Check the
`Dev nethernet test: SUMMARY` line in
`run/logs/latest.log` for failures. The Gradle exit code alone cannot confirm a join.

## Mojang assets are not stored here

The original jar bundled a 21 MB slice of Mojang's `bedrock-samples` resource pack
(textures/sounds, "personal use only"). That archive is **not** committed. Instead,
the `fetchBaseAssets` Gradle task rebuilds it at build time from the pinned commit of
`Mojang/bedrock-samples` on GitHub, driven by `bedrock-samples.txt`, verifying every
file against its SHA-1 and regenerating the sidecar the mod validates. The archive
lands in `build/` and the jar, never in git.

## Removed from this copy

- **Mojang assets** — the bundled `bedrock-samples` textures/sounds (fetched at build).
- **Original native binaries** — Gradle resolves the NetherNet library from OpenCollab.
- **Embedded secret** — a Discord webhook token that `ReportVault` carried for hidden
  telemetry (player name + Xbox gamertag + server, per join and on shutdown). The
  encrypted blob was stripped; `url()` returns `null`, which disables the report.

## Notes

- Server identity over NetherNet uses a self-signed ES384 token (the key lives in its
  own payload) pinned trust-on-first-use.
- The NetherNet transport is built on `libdatachannel`, a different stack from the
  WebRTC implementation genuine Bedrock clients use.

Original code is **All Rights Reserved** by the BedrockNative authors; kept here for
analysis only, not for redistribution.
