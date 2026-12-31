# Frequency Lens

A [Functional Storage](https://modrinth.com/mod/functional-storage) add-on for Minecraft Forge 1.20.1.
Hold the lens to see every Ender Drawer on a frequency, or every storage holding an item or fluid,
outlined through walls. Two more lenses find what is wrong with GregTech multiblocks, and what slows a whole
production line down.

[Download](https://github.com/slopmonium/frequency-lens/releases/latest) · [User guide](docs/user-guide.md) · [All documentation](#documentation)

![Ender Drawers on the lens's linked frequency outlined in purple, and storage holding the searched item outlined in one colour per frequency](docs/screenshots/ground-linked-and-search.jpg)

*Purple marks the linked frequency. Every other colour is a frequency holding the searched item.*

## Features

- **Frequency highlighting:** link the lens to an Ender Drawer to outline every drawer on its frequency.
- **Item and fluid search:** find nearby storage that holds an item or fluid, with one colour per
  frequency.
- **Tracer lines and activity arrows:** optionally draw lines to each match, and see what is moving in or
  out.
- **Multiblock Lens:** with GregTech installed, outline the blocks that keep a multiblock from forming, or
  see what a formed one is missing to run a recipe. Click a running one to see what limits it, such as a
  generator's rotor holder, input hatch or dynamo hatch.
- **Line Lens:** with GregTech installed, right-click a pipe or machine to watch its whole production line
  live, and find the machine, pipe or input that holds it back.
- **Mod integrations:** GregTech Ender Links, Pipez, Applied Energistics 2 P2P tunnels, and EMI drag and drop.

## Getting started

| Action | Result |
|---|---|
| Right-click an Ender Drawer | Link the lens to its frequency |
| Right-click the air | Open the lens menu to set a search or change settings |
| Hold the lens in either hand | Show the highlights |
| Sneak + right-click the air | Unlink the lens |

The [user guide](docs/user-guide.md) has the recipe and covers each feature in detail. The
[Multiblock Lens](docs/multiblock-lens.md) and the [Line Lens](docs/line-lens.md) are separate items with
their own pages.

## Requirements

| Mod | Version | Status |
|---|---|---|
| Minecraft Forge | 1.20.1, 47.x | Required |
| [Functional Storage](https://modrinth.com/mod/functional-storage) | 1.2.x | Required |
| [Titanium](https://modrinth.com/mod/titanium) | 1.20.1 | Required by Functional Storage |
| [EMI](https://modrinth.com/mod/emi) | 1.1+ | Optional |
| [GregTech CEu Modern, StarT fork](https://github.com/StarT-Dev-Team/GTM-StarT-Fork) | 1.7.1+ | Optional |
| [Applied Energistics 2](https://modrinth.com/mod/ae2) | 15.x | Optional |
| [Pipez](https://modrinth.com/mod/pipez) | 1.2.x | Optional |

Install the mod on both the client and the server.

## Documentation

- [User guide](docs/user-guide.md): recipe, linking, searching and the lens menu
- [Multiblock Lens](docs/multiblock-lens.md): finding problems with GregTech multiblocks
- [Line Lens](docs/line-lens.md): finding what slows a production line down
- [Settings](docs/settings.md): lens settings and config files
- [Mod integrations](docs/integrations.md): GregTech, Applied Energistics 2, Pipez and EMI
- [Development](docs/development.md): building, releasing and in-game tests
- [Architecture](docs/architecture.md): how the mod works internally

## License

[MIT](LICENSE)
