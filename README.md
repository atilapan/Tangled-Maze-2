# TangledMaze

A spigot plugin for easily creating and customizing mazes in Minecraft. With a WorldEdit like wand you can visually select areas to build a maze in. This way you have full control over the shape (and dimensions) of your mazes!

For downloads & more information:
<https://www.spigotmc.org/resources/tangled-maze.59284/>


## Features
- Building mazes from rectangles, circles and triangles
- Maze generation that adapts to height differences in the terrain
- Highly customizable maze settings for sizes of paths, walls and composition of building blocks
- Ability to set multiple entrances and exits for a maze
- Possibility to add a roof and change the floor of the maze
- Maze solving feature to see the path connecting all exits in a maze

## New features

- Circular theta mazes with multi-ring crossings and adjustable branching.
- Multiple solutions with full-width highlighting and longer separation when generating two routes.
- Shared templates that save settings, block palettes, selections, and openings. Use them from the wand menu, console, command blocks, or scripts.
- Saved builds that can be restored after reconnecting or restarting the server. The resolved seed is available through the GUI and commands.
- Optional per-player limited view with persistent sector discovery and incremental block updates.

## Theta mazes

Select a circle with the existing wand and run `/maze start`. Use `/maze type theta` before building. For a doughnut, select a concentric inner circle and run `/maze cut`, then mark the openings by hand with the exit wand.

Circular corridor and wall bands keep the same radial thickness. Divider walls and openings between rings flare outward, with the configured widths measured at the narrow end.

Outer rings have more sectors. Higher curliness divides theta rings into shorter sectors and favors zig-zags back toward the previous ring. Lower curliness favors longer arcs. A walled radial crossing can pass through an intermediate ring when there is enough space.

Set `/maze setting radialcrossing 0` for crossings with walls on both sides (the default). Set `/maze setting radialcrossing 1` to add a doorway into the intermediate ring on one side. Unbuild an existing maze before building with the new setting. The build message reports the crossings placed.

Use `/maze setting crossingpriority 90` to set the percentage chance that theta generation tries a ring crossing first when both an along-ring connection and a crossing are available. The range is 0–100 and the default is 90. Higher values also reserve more walled crossings when there is room. At 0 the generator favors staying on the same ring and skips reserving walled crossings.

Use `/maze setting e <0-100>` to influence how much of the theta maze the solution visits. E defaults to 50. Lower values favor longer solutions, while higher values favor shorter ones. E compares alternative connections between the same sectors when two or more openings are marked.

Use `/maze setting r <0-100>` to adjust the river factor. R defaults to 90. Higher values favor fewer, longer dead ends, and lower values favor many short dead ends.

A full circle has a solid core. One marked inner opening makes the center a destination. Multiple marked inner openings connect to the same central area. Use `/maze type grid` to switch an editable maze back to the rectangular passage layout.

Use `/maze setting solutions <1-16>` or **Maze Settings → solutions** to set the number of routes. The default is 1. For multiple routes, mark exactly two openings and rebuild. When you request two routes, the generator favors openings that keep both routes separate for longer. Routes may share corridors, and `/maze solve` highlights them together. If the layout cannot fit the requested count, the build reports an error.

## Maze templates

Right-click with the maze wand to open the menu. **Maze Settings** lets you choose the layout, change dimensions, pick named limited-view and crossing modes, and edit wall, floor, roof, and mask materials. **Build and Restore** shows the current build seed, controls the solution overlay, and builds or restores maze parts. **Maze Templates** lets you save, inspect, load, overwrite, or delete a server-wide template. Template cards and details show the saved world and X, Y, and Z bounds. The menu prompts for names and weighted block lists in chat. After loading a template with a saved selection, click **Build walls**. Use **Show solution** and **Hide solution** to control your own solution overlay.

Use `/maze template create <name>` to save your current maze type, generation settings such as wall height and path width, and weighted wall, floor, and roof palettes. All maze builders can load and edit the same templates, and templates survive server restarts. Existing private templates are imported once, with numbered suffixes for duplicate names. An unset floor or roof palette uses the saved wall palette when that part is built.

Run `/maze template` or `/maze template list`, click **Load**, then run `/maze build` on your started maze with its marked openings. You can also use `/maze template load <name>`. Each load sets the seed to 0 for fresh generation. Templates also save the active maze area and its marked openings at their original location. Save or update the preset after marking its openings. Loading uses the saved coordinates in the saved world. Templates saved before this feature need to be updated once with the desired area.

Use `/maze template show <name>` to inspect a preset, `/maze template update <name>` to replace it with your current settings, or `/maze template delete <name>` to remove it.

### Command blocks and scripts

These commands take a shared template name and run from a player, console, RCON, or a command block with the normal Tangled Maze build permission. Use a template with a saved selection and marked openings. Named actions resolve the saved world and build at the template coordinates, even if the sender is somewhere else.

| Command | Action |
| --- | --- |
| `/maze template list` or `/maze template show arena` | List templates or inspect a saved preset |
| `/maze template load arena` | Select the saved area, or reselect its existing build |
| `/maze template build arena` | Generate walls using the saved settings and palette |
| `/maze template build arena all` | Build walls, floor, and roof, or complete missing parts |
| `/maze template build arena hollow` | Generate hollow walls |
| `/maze template unbuild arena` | Restore the original area and clear its limited-view mask |
| `/maze template unbuild arena roof` | Restore only the roof. Floor works the same way |
| `/maze template status arena` or `/maze template seed arena` | Check for a build or read its resolved seed |

Named build and unbuild actions can run directly, including after a restart, with no preceding load. In-game, `/maze template load arena` followed by `/maze unbuild` also works for a saved build. Command blocks and scripts should use the named commands, especially when several sources control different mazes. Creating or updating a preset uses an in-game selection.

Use `/maze seed` for the active build. It shows the actual positive seed, including when the build was generated with the random seed setting.

## Built maze backups

New builds save their original blocks and selection before placing blocks. After a restart, load the template and run `/maze unbuild`, or run `/maze template unbuild <name>` directly, to restore the original blocks and remove the mask. For a maze without a template, select its original footprint and run `/maze start` if you need to switch to that build. Mazes built before backup support require a separate world backup for restoration after a restart.

## Limited view

Limited view is off by default. It is available on Minecraft 1.21.5 or newer with the
[PacketEvents Spigot plugin](https://modrinth.com/plugin/packetevents) installed. This branch builds against PacketEvents 2.13.0.

Before building the walls, choose **Maze Settings → Limited view**. **3** enables discovery. **1** and **2**
keep the earlier chunk-radius modes, and **0** turns limited view off. Templates save the choice.
Unbuild and rebuild to change the mode of an existing maze.

Discovery previews the entrance sector at the first marked opening. Once inside, it reveals the player’s current sector and all sectors
within two open connections of it. Theta mazes use their curved sectors and radial crossings. Grid
mazes use junctions and rooms as sectors. Explored sectors stay visible to that player. Teleporting
into an unexplored area does not reveal it. Discovery is saved on a normal shutdown.

Discovery layouts from the earlier preview keep their sightline reveal until you unbuild and rebuild
the maze to save its sector data. Full-height masking applies to both saved and newly built mazes.

**Maze Settings → Limited view mask block** accepts a solid, opaque block such as stone, bricks or deepslate.
Stone is the default for older templates and builds. The selected block is saved with templates and with the arena when
its walls are built. To change an existing arena's mask block, unbuild and rebuild it with the new setting.

Limited view fills the concealed volume from just above each column's floor to the maze top with the configured block. The floor and terrain below stay visible. Existing masks gain the height profile from their saved build backup on restart. Older masks without a backup can recover saved passage heights in discovery mode. Rebuild those mazes to update the entire footprint. Revealed sectors and exterior walls show their real blocks through the wall thickness. Older discovery layouts without a saved wall width use three blocks.
Terrain outside the footprint and cutouts stay visible. Maze blocks are revealed at maze height during regular
play. Spectators keep the mask unless they have the `tangledmaze.limitedview.bypass` permission. This permission is
off by default, including for operators. Limited view changes what players receive. Server movement rules still apply.
Masks created by the earlier preview without footprint data keep their rectangular bounds until reconstructed from a build.
Use Xaero fair-play alongside it. Players can still cache what they have already seen, and lighting, entities, or older
map caches can give away clues.

Masks are saved in the plugin's `limited-view.yml` before block placement and are reapplied on a server restart.
Keep PacketEvents installed and Tangled Maze enabled while hosting protected mazes. A normal full unbuild removes its mask.
To retire a mask from an older build without a saved backup, stop the server and remove that arena's entry from `limited-view.yml`.

## Development

To compile the jar directly to the `server/plugins` folder, the pom.xml makes use of a user specific maven property defined in `~/.m2/settings.xml`:
```xml
<settings>
  <profiles>
    <profile>
      <id>local-build</id>
      <properties>
        <plugin.output.dir>path/to/server/plugins</plugin.output.dir>
      </properties>
    </profile>
  </profiles>

  <activeProfiles>
    <activeProfile>local-build</activeProfile>
  </activeProfiles>
</settings>
```

To be able to compile the plugin with the [LootChest](https://www.spigotmc.org/resources/lootchest.61564/) dependency, you need to install the LootChest jar file in your local maven repository:

```shell
mvn install:install-file \
  -Dfile=path/to/lootchest.jar \
  -DgroupId=fr.black_eyes.lootchest \
  -DartifactId=LootChest \
  -Dversion=X.X.X \
  -Dpackaging=jar \
  -DgeneratePom=true
```

`mvn clean package` to generate plugin jar in previously set directory