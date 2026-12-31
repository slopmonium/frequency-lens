# Development

[Back to README](../README.md)

- [Building](#building)
- [Development dependencies](#development-dependencies)
- [Releases](#releases)
- [In-game tests and screenshots](#in-game-tests-and-screenshots)
- [Item icons](#item-icons)

For how the code is organised, see [Architecture](architecture.md).

## Building

Requires JDK 17 or later.

```bash
./gradlew build
```

The jar is written to `build/libs/frequencylens-<version>.jar`.

```bash
./gradlew runClient
```

This starts a development client with Functional Storage, Titanium, EMI, GregTech (StarT fork) and
Applied Energistics 2 (StarT fork, with GuideME, which AE2 requires).

## Development dependencies

GregTech and AE2 are compiled against and loaded in development runs. They are optional in `mods.toml`
and never bundled. Both come from the StarT maven, `https://repo.expandium.net/snapshots`, with their
versions pinned in `gradle.properties`.

- **GregTech** (`gtceu_start_version`): the build also compiles against the LDLib, Registrate and
  Configuration jars inside GregTech's jar (task `extractGtceuLibraries`).
- **AE2** (`ae2_version`): the StarT fork is used because the StarT GregTech build calls AE2 API that
  official AE2 doesn't have. The lens itself only uses AE2's part API, which official AE2 15.x has too.
- **Embeddium** (`embeddium_version`): only loaded in development runs. The LDLib2 snapshot inside GregTech
  crashes without it when it draws casings with connected textures.

The GregTech version is a snapshot. If the StarT maven drops it, set `gtceu_start_version` to a newer one
from that repository's `maven-metadata.xml`.

### Supported GregTech versions

GregTech's released versions are not on that maven, and their API differs from the snapshot's. The mod has
to run on both, so `./gradlew build` also checks (task `checkGregTechApi`) that every GregTech class, method
and field the jar uses exists in the snapshot and in each release listed in `gradle/gregtech-api`. Anything
missing fails the build with the line that uses it.

To add a release, list its API from its jar:

```bash
./gradlew dumpGregTechApi -Pgtceu_jar=/path/to/gtceu-st-1.20.1-1.7.1c.jar -Papi_version=1.7.1c
```

What the mod looks up by name (reflection and mixins) is listed in `ApiCheck.BY_NAME` and has to be kept up
to date by hand.

To run the game or the in-game tests with a release, add `-Pgtceu_jar=<path>` to `runClient` or
`runScreenshots`.

## Releases

`.github/workflows/build.yml` builds the jar on every push to `main`, on pull requests and on manual
runs, and uploads it as a workflow artifact.

To publish a release, push a version tag:

```bash
git tag v1.2.3
```

```bash
git push origin v1.2.3
```

The workflow builds `frequencylens-1.2.3.jar`, using the tag's version instead of `mod_version` in
`gradle.properties`, and creates a GitHub Release with the jar and generated release notes.

## In-game tests and screenshots

`src/screenshots` is a separate development-only mod that is never included in the release jar. It builds
a demo world, drives the real client, logs PASS/FAIL checks and takes screenshots.

```bash
xvfb-run -s "-screen 0 1600x900x24 +extension GLX" ./gradlew runScreenshots
```

To run only one part, in a directory of its own such as `run-screenshots-line`, add one of these:

| Option | Part |
|---|---|
| `-Pshots=multiblock` | Everything for the Multiblock Lens and the Line Lens |
| `-Pshots=audit` | Single machines and hatches, running machines and lines |
| `-Pshots=bottleneck` | Running machines |
| `-Pshots=line` | The Line Lens on small lines |
| `-Pshots=platline` | The Line Lens on a platinum line |
| `-Pshots=voidline -Pstart_pack=<path>` | The Line Lens on a line of void miners from Star Technology, see below |
| `-Pshots=bigline` | The Line Lens on lines of 160 and more machines |

The void miners and the machines for their ores are KubeJS scripts of the
[Star Technology modpack](https://github.com/StarT-Dev-Team/Star-Technology). `-Pstart_pack` takes the path to a copy of
that repository, and the test client runs the scripts it needs from there. StarT Core isn't loaded, so machines that need
it are left out. The scripts need GregTech 1.7.1, so add `-Pgtceu_jar=<path>` too.

To finish sooner, the tests run in a flat world with the lowest graphics settings. `-Pscenery` brings back hills
and better graphics; use it to make new pictures for these pages. Development runs also load ModernFix,
FerriteCore and Radium, which many modpacks have; `-Pplain` leaves them out.

| Area | What is checked |
|---|---|
| Highlights | Offhand use, putting the lens away, colours per frequency and the colour key |
| Searches | Items and fluids, normal drawers, and locked empty drawers |
| Filter slot | Shift-click, clearing, the locked lens slot, bucket-set fluids, and EMI drag and drop of an item and a fluid |
| Settings | Gear, back button, inventory key, Escape, storage-kind toggles and tracer lines |
| GregTech | Linking to a cover; centre and edge cells of the face grid; a cell with no link leaves the lens and machine alone |
| AE2 | Two tunnels on one cable bus link separately, buried tunnels are highlighted, and a tunnel without a frequency leaves the lens alone |
| Activity arrows | Drawers filling, emptying, both and idle; two Ender Drawers on one frequency; a storage controller; and GregTech tanks sharing a fluid channel |
| Multiblock Lens | Wrong, missing and extra blocks; a missing hatch; the report for each kind of recipe problem; a generator with a full dynamo hatch, no lubricant and a blocked intake; the special needs of single machines and hatches (`AuditShots`); data hatches and data banks (`DataHatchShots`); running generators, boilers and other machines that are each held back by something else (`BottleneckShots`); cleanrooms of random sizes with random blocks broken; and every GregTech multiblock compared with GregTech's own check, whole and with random blocks broken |
| Line Lens | Small production lines that run side by side, each held back by something else: the cause it names, the block it marks, and whether everything it counted matches what the storages gained and lost (`LineShots`) |
| Large lines | GregTech's platinum line with its real recipes, and 160 machines on shared pipes: how much every machine runs compared with a count made without the lens, whether following its advice helps, and what watching costs (`PlatlineShots`, `BigLineShots`) |

The images in `docs/screenshots` are cropped from its output.

## Item icons

`tools/gen_lens_icons.py` draws the lenses from one shape. Run it after changing a colour or the shape:

```bash
python3 tools/gen_lens_icons.py
```
