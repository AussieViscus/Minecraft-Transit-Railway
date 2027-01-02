## Minecraft Transit Railway 4.0.0

_Minecraft Transit Railway_ is a [Minecraft mod](https://minecraft.wiki/w/Mods) that allows you to build your own transport network with automated trains, boats, cable cars, and planes!

Version 4.0.0 is a complete rewrite from scratch. The vehicle simulation code has been separated from the Minecraft instance, greatly reducing lag on Minecraft servers.

## Major Features in 4.0.0

- Custom train configuration
- Realistic bogies and train movement
- Improved signalling
- Sideways elevators
- OBJ features ported over from Nemo's Transit Expansion
- Vehicle swaying effect
- New online system map and OneBusAway integration
- Client-side FPS improvements and server-side TPS improvements

[See these features in detail.](https://www.youtube.com/playlist?list=PLp0jZgheSlXuQCXu9UynrKuBnq2Ef_TSI)

[![Video Trailer](https://github.com/jonafanho/Minecraft-Transit-Railway/blob/master/images/footer/video-preview.png)](https://www.youtube.com/watch?v=1cZfU7t4cAk)

Please report any issues or bugs you find; that would be greatly appreciated! Refer to the [todo list](https://github.com/jonafanho/Minecraft-Transit-Railway/projects/2) to see currently known issues.

## Downloads and Installation

Head over to the [Modrinth page](https://modrinth.com/mod/minecraft-transit-railway) to download the mod or to see the project information.

## Guide

The [Victorian railway changelog](CHANGELOG.md) covers signal aspects, train operation, the VicTrains fleet, construction tools and rendering changes.

See [CBTC and Metro passenger displays](tools/victrains/CBTC.md) to set up moving block, mark the two boundaries and configure a platform or station board. The [mounting guide](tools/victrains/CBTC.md#hang-a-pid) covers automatic ceiling bolts, wall arms and single- or double-arm poles.

The [VicTrains driving guide](tools/victrains/DRIVING.md) covers cab horns, ATO warnings, speed curves, saved templates and platform alignment.

The [X'Trapolis 2.0 guide](tools/victrains/XT2.md) covers adding a six-car set, coupling two sets, fitting the platform screens and using the driving desk.

Use the [VR Platform Builder](examples/VR-Platform-Builder.md) to lay a single-sided or island platform and fit Metro Tunnel screens for the HCMT or X'Trapolis 2.0.

See [Approach speeds at a junction](examples/Approach-Speeds.md) for a worked example of different speed limits on the same track for through and diverging trains.

See [Medium speed when the next signal is at stop](examples/Medium-Speed.md) to set a conditional speed on one rail within a longer signal block.

There is a [new wiki](https://wiki.minecrafttransitrailway.com/start) for the mod. Take a look.

## Recommended Addons

- [MTR London Underground Addon](https://modrinth.com/mod/the-tube)
- [Joban Client Mod](https://modrinth.com/mod/jcm)
- [Station Decoration](https://modrinth.com/mod/station-decoration)
- [Russian Metro Addon](https://modrinth.com/mod/russian-metro-addon)

## Contributing

### Help Translate the Mod!

The [Crowdin site for the Minecraft Transit Railway mod](https://crwd.in/minecraft-transit-railway) is available!

Crowdin is a cloud-based platform for translators to contribute to a project. With your help, we can translate the mod into many different languages. You may create a free account to start translating.

[![Crowdin](https://badges.crowdin.net/minecraft-transit-railway/localized.svg)](https://crowdin.com/project/minecraft-transit-railway)

### Adding Features

1. Fork this project
2. On your fork, create a new branch based on the development version branch
3. Commit your changes to the new branch
4. Make a Pull Request to merge your branch into the development version of this repository

### Building

The root `build/` directory contains disposable output. Gradle can start with it empty. Keep the wrapper, `buildSrc/`, `libs/`, module sources and website sources. [VicTrains asset generation](tools/victrains/README.md#resource-pack-sources) is a separate workflow.

Build and package **Fabric for Minecraft 1.20.1** for Victorian releases. Both local builds and [GitHub Actions](.github/workflows/build.yml) use this target by default. On a fresh checkout, follow the workflow to generate the website files and compile the Angular app into `website/dist/`. Then run these commands from the repository root.

```gradle
gradlew fabric:setupFiles
gradlew fabric:build
```

Gradle writes the full client and singleplayer mod here.

```
<root>/build/release/MTR-fabric-<mod version>+1.20.1.jar
```

Run `gradlew fabric:build -PexcludeAssets=true` for the dedicated server JAR. The optional Forge project loads only when explicitly requested by task name or with `-PwithForge=true`.

## License

This project is licensed under the [MIT License](https://opensource.org/licenses/MIT). All [Noto fonts](http://www.google.com/get/noto/), bundled with this mod, are licensed under the [Open Font License](http://scripts.sil.org/OFL).

## Questions? Comments? Complaints?

Let's connect.

<a href="https://discord.gg/PVZ2nfUaTW" target="_blank"><img src="https://github.com/jonafanho/Minecraft-Transit-Railway/blob/master/images/footer/discord.png" alt="Discord" width=64></a>
&nbsp;
<a href="https://www.linkedin.com/in/jonathanho33" target="_blank"><img src="https://github.com/jonafanho/Minecraft-Transit-Railway/blob/master/images/footer/linked_in.png" alt="LinkedIn" width=64></a>
&nbsp;
<a href="mailto:jonho.minecraft@gmail.com" target="_blank"><img src="https://github.com/jonafanho/Minecraft-Transit-Railway/blob/master/images/footer/email.png" alt="Email" width=64></a>
&nbsp;
<a href="https://www.patreon.com/minecraft_transit_railway" target="_blank"><img src="https://github.com/jonafanho/Minecraft-Transit-Railway/blob/master/images/footer/patreon.png" alt="Patreon" width=64></a>
