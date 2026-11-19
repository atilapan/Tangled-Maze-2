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

## Theta mazes

Select a circle with the existing wand and run `/maze start`. Use `/maze type theta` before building. For a doughnut, select a concentric inner circle and run `/maze cut`, then mark the openings by hand with the exit wand.

Circular corridor and wall bands keep the same radial thickness. Divider walls and openings between rings flare outward, with the configured widths measured at the narrow end.

Outer rings have more sectors. Higher curliness divides theta rings into shorter sectors and favors zig-zags back toward the previous ring. Lower curliness favors longer arcs. A walled radial crossing can pass through an intermediate ring when there is enough space.

Set `/maze setting radialcrossing 0` for crossings with walls on both sides (the default). Set `/maze setting radialcrossing 1` to add a doorway into the intermediate ring on one side. Unbuild an existing maze before building with the new setting. The build message reports the crossings placed.

Use `/maze setting crossingpriority 90` to set the percentage chance that theta generation tries a ring crossing first when both an along-ring connection and a crossing are available. The range is 0–100 and the default is 90. Higher values also reserve more walled crossings when there is room. At 0 the generator favors staying on the same ring and skips reserving walled crossings.

Use `/maze setting e <0-100>` to influence how much of the theta maze the solution visits. E defaults to 50. Lower values favor longer solutions, while higher values favor shorter ones. E compares alternative connections between the same sectors when two or more openings are marked.

Use `/maze setting r <0-100>` to adjust the river factor. R defaults to 90. Higher values favor fewer, longer dead ends, and lower values favor many short dead ends.

A full circle has a solid core. One marked inner opening makes the center a destination. Multiple marked inner openings connect to the same central area. Use `/maze type grid` to switch an editable maze back to the rectangular passage layout.

## Maze templates

Right-click with the maze wand to open the menu. **Maze Settings** edits the generator type, dimensions, and palettes. **Maze Templates** lets you save, inspect, load, overwrite, or delete a private template. The menu prompts for names and weighted block lists in chat. After loading a template with a saved selection, click **Build walls**. Use **Show solution** and **Hide solution** to control your own solution overlay.

Use `/maze template create <name>` to save your current maze type, generation settings such as wall height and path width, and weighted wall, floor, and roof palettes. Templates are saved per player and survive server restarts. An unset floor or roof palette uses the saved wall palette when that part is built.

Run `/maze template` or `/maze template list`, click **Load**, then run `/maze build` on your started maze with its marked openings. You can also use `/maze template load <name>`. Each load sets the seed to 0 for fresh generation. Templates also save the active maze area and its marked openings at their original location. Save or update the preset after marking its openings, then load it in the same world to rebuild. Templates saved before this feature need to be updated once with the desired area.

Use `/maze template show <name>` to inspect a preset, `/maze template update <name>` to replace it with your current settings, or `/maze template delete <name>` to remove it.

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

Limited view fills the concealed volume from floor to top with the configured block. Revealed sectors and exterior walls show their real blocks.
Terrain outside the footprint and cutouts stay visible. Maze blocks are revealed at maze height during regular
play. Spectators keep the mask unless they have the `tangledmaze.limitedview.bypass` permission. This permission is
off by default, including for operators. Limited view changes what players receive. Server movement rules still apply.
Masks created by the earlier preview without footprint data keep their rectangular bounds until reconstructed from a build.
Use Xaero fair-play alongside it. Players can still cache what they have already seen, and lighting, entities, or older
map caches can give away clues.

Masks are saved in the plugin's `limited-view.yml` before block placement and are reapplied on a server restart.
Keep PacketEvents installed and Tangled Maze enabled while hosting protected mazes. A normal full unbuild removes its mask.
To retire a mask left by a previous server session, stop the server and remove that arena's entry from `limited-view.yml`.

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