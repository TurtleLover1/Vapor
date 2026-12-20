# Vapor

Vapor runs Minecraft 1.7.10 on Forge 10.13.4.1614 and starts Paper 1.7's Bukkit plugin runtime after Forge finishes starting the server. Forge loads mods from `mods/` and Paper loads plugins from `plugins/` in the server's working directory.

## Build and run

Set `JAVA_HOME` to a JDK 8 installation and run:

```sh
./gradlew buildVaporServer
```

On Windows, run `gradlew.bat buildVaporServer`. Copy `build/distributions/vapor/Vapor.jar` to your server directory. The jar contains the Forge libraries and vanilla server needed at runtime. Start it from your server directory with:

```sh
java -Xmx1G -jar Vapor.jar nogui
```

Forge runs on Java 8. If your `java` command uses a newer JDK, the launcher looks for Java 8 on your machine. Set `VAPOR_JAVA8_HOME` to select a Java 8 installation explicitly. Minecraft prompts for its EULA on the first launch. After Forge prints `Done`, Vapor loads and enables Paper plugins. Both Bukkit plugin load phases run after Forge startup, with `STARTUP` plugins enabled before `POSTWORLD` plugins.

Vapor uses Paper's plugin loader, command map, permission implementation and scheduler. Its Forge adapters support server status, plugin commands and aliases, player and world access, chunk loading callbacks, and block access. Full CraftBukkit internals, inventories, scoreboards and complete gameplay event coverage require additional ports.

## Prepare the sources

Install Git and set `JAVA_HOME` to a JDK 8 installation. On Windows, use Git for Windows so Gradle can invoke Git Bash. The standalone Paper build uses Maven 3 (at least 3.6.1).

```sh
./gradlew setupSources
```

Use `gradlew.bat setupSources` from PowerShell. To prepare one workspace, run `setupForgeSources` or `setupPaperSources`.

- `upstream/forge` is the official Forge checkout, including FML. Its ForgeGradle wrapper downloads and decompiles Minecraft, applies the FML and Forge patches, and generates the mapped `eclipse/Forge` workspace.
- `upstream/paper` pins the archived Paper 1.7 source tree. Paper's patch script generates `PaperSpigot-API` and `PaperSpigot-Server` inside that checkout. Paper 1.7's historical directories and API names reflect its inheritance from Spigot.

## Edit and regenerate patches

| Edit in | Run | Output |
| --- | --- | --- |
| `upstream/forge/src` or `upstream/forge/fml/src` | `./gradlew rebuildForgePatches` | `patches/forge/<package>/<File>.java.patch` |
| `upstream/forge/eclipse/Forge/src/main/java/net/minecraft` | `./gradlew rebuildMinecraftPatches` | `patches/minecraft/net/minecraft/<File>.java.patch` |
| `upstream/paper/PaperSpigot-API` or `upstream/paper/PaperSpigot-Server` | `./gradlew rebuildPaperPatches` | `patches/paper/<module>/<package>/<File>.java.patch` |

Each edited file gets its own patch. For example, a change to `net/minecraft/server/MinecraftServer.java` is exported to `patches/minecraft/net/minecraft/server/MinecraftServer.java.patch`. Changes to the FML Minecraft patch layer go under `patches/minecraft/fml/`. Minecraft exports record changes to ForgeGradle's native patches and skip updates that only refresh patch context.

Use `git add -N` in the relevant source repository to include new Forge or Paper source files in an export. Regenerate Minecraft patches before rerunning Forge setup so the generated workspace can be reproduced from the patch files.

The root `check` task verifies both upstream pins and runs the lifecycle tests. `assemble` builds the combined Vapor server and the standalone source components. `buildForgeSources` and `buildPaperSources` build those components individually. The Paper build compiles its OverMapped Maven plugin from the pinned 0.0.2 release source.

## Research references

- [Paper-1.7](https://github.com/PaperMC/Paper-1.7)
- [ThermosX](https://github.com/DireClanMC/ThermosX)
- [Crucible](https://github.com/CrucibleMC/Crucible)
