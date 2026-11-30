# Changelog

**26.3-11.0.x : Minecraft 26.3**

- Capsule for Minecraft 26.3, on NeoForge (`Capsule-neoforge-26.3-...jar`, requires NeoForge 26.3) and Fabric (`Capsule-fabric-26.3-...jar`, requires Fabric Loader 0.20, Fabric API 0.166.2 or later and Forge Config API Port 26.3). Same features, recipes and config options as 10.0 on 26.2; the config file is still `config/capsule-common.toml` on both loaders
- Upgrading from 10.0 (26.2): config files and worlds carry over. As for every Minecraft upgrade, undeploy the capsules that are deployed before opening the world on 26.3
- The deploy preview, the capture animation and the capture base and recall boxes work with the new Improved Transparency video option (order independent transparency), which crashed the game otherwise
- The capture base still drops itself only when it survives an explosion (26.3 reads loot conditions under a new key and ignores the old one)
- Blueprints count the new straw bed once for its two halves, like the other beds, and keep the poplar signs, hanging signs and shelf with their text and books. Existing installs: delete `config/capsule/blueprint_whitelist.json` to get the new list
- Blueprints ask for the right number of items for tall flowers and grass, small dripleaves, pitcher plants, candles, sea pickles, turtle eggs, petals, leaf litter, snow layers, glow lichen, sculk veins, resin clumps, vines, candle cakes, charged respawn anchors, full cauldrons and dirt paths, as in 10.0 (see below)
- The label screen also closes with Enter on the numeric keypad (26.3 reads keys through SDL)
- Corail Tombstone, the last mod of the known incompatibilities with a 26.2 version, has no 26.3 version: its incompatibility is not tested on 26.3
- Iris shader packs: the preview keeps working with Iris 1.11.7 on Fabric. On NeoForge no Iris version loads with NeoForge 26.3 yet, so it is not tested there

**26.2-10.0.x : Minecraft 26.2**

- Capsule for Minecraft 26.2, on NeoForge (`Capsule-neoforge-26.2-...jar`, requires NeoForge 26.2) and Fabric (`Capsule-fabric-26.2-...jar`, requires Fabric Loader 0.20, Fabric API 0.161 or later and Forge Config API Port 26.2). Same features, recipes and config options (`config/capsule-common.toml`, `config/capsule-client.toml`) as 9.1 on 1.21.1
- Upgrading from Capsule 9.x: the files of `config/capsule` written by 9.x are not converted to the 26.2 formats. Keep your own templates (`rewards`, `starters`, `prefabs`), then delete the rest of `config/capsule` (or the whole folder if you have no template of your own) to get the new defaults. A file Capsule cannot read is reported with one error in the server log naming the file and how to restore its default, and the feature using it is skipped. A missing `prefab_blueprint_recipe.json` is recreated from the default
- Upgrading a world: undeploy the capsules that are deployed before opening the world on 26.2. Undeploying on 26.2 a capsule deployed on 1.21.1 can capture blocks that were there before it was deployed. Capsules that are not deployed (empty, linked, blueprints, one-use, rewards) and capture bases keep their content. A capsule held by a capture base is converted to the 26.2 item format when the base loads, so it keeps its color and enchantments (Minecraft converts the items of vanilla containers only)
- EMI is not supported on 26.2 (EMI has no 26.x version yet); recipes and information pages show in JEI and REI. Refined Storage, Mekanism, Immersive Engineering and Super Factory Manager have no 26.2 version, so their known incompatibilities are not tested on 26.2
- Blueprint whitelist updated to the 26.2 block entities: copper chests, shelves, pale oak signs, copper golem statues, the creaking heart and potent sulfur are kept in blueprints like their 1.21.1 counterparts; beds have no block entity any more. Existing installs: delete `config/capsule/blueprint_whitelist.json` to get the new list
- Fix blueprints asking for the wrong number of items to recharge: tall flowers, tall grass, large ferns, small dripleaves and pitcher plants cost one item for their two halves (they cost two); candles, sea pickles, turtle eggs, pink petals, wildflowers, leaf litter and snow layers cost one item per candle, pickle, egg, petal or layer, and glow lichen, sculk veins, resin clumps and vines one per covered face (they cost one). Candle cakes also cost their candle, charged respawn anchors their glowstone, full water, lava and powder snow cauldrons their bucket, and dirt paths cost dirt, like farmland
- Item frames and paintings deploy on their block: Minecraft now saves the block they hang on in a new format, and Capsule moves that one with the deploy (templates of 9.x are converted when they load). Without it a frame deployed far from where it was captured kept the block of the capture and logged "Block-attached entity at invalid position"
- Fix captures taking the entities (armor stands, item frames, paintings, minecarts) of a claim that the player may not change: they are checked with the blocks and stay in place, also in a zone without blocks, and a capsule holding only entities can no longer deploy them in another player's claim.
- Fix REI and JEI listing no capsule tier (only the bare capsule item and the capture base) and showing no capsule recipe or information page when they load before the client reads the recipes ("Some required capsule recipe is missing" in the log). REI always did on NeoForge on the first join after starting the game with its option `registerRecipesInAnotherThread` off: it reloads when the vanilla recipe packet arrives, and the client reads the recipes afterwards, from NeoForge's recipe payload. Capsule now adds the capsules, their recipes and information pages to REI and JEI once the client has read the recipes
- The capsule counter, which only seeds the names of new templates, is kept once per server (`<world>/data/capsule/capsule_data.dat`) instead of once per dimension. It starts again at 0 in upgraded worlds; names already taken are skipped, so no template is overwritten

**1.21.1-9.1.x : Fabric support, Loyalty, claim mods and bug fixes**

- New: Fabric build for Minecraft 1.21.1 (`Capsule-fabric-1.21.1-...jar`), requires Fabric API and Forge Config API Port. Same config file (`config/capsule-common.toml`), recipes and features as the NeoForge build
- The NeoForge jar is now named `Capsule-neoforge-1.21.1-...jar`, built with ModDevGradle against NeoForge 21.1.255; it requires NeoForge 21.1 or later and Minecraft 1.21.1
- New: vanilla Loyalty brings thrown capsules back and replaces the Recall enchantment (#123, #96). Capsules take Loyalty (any level) from the enchanting table or from a book on the anvil, not the other trident enchantments. Capsules already enchanted with Recall keep coming back; Recall can no longer be obtained. `/capsule giveLinked <template> <player> true` gives the capsule with Loyalty (argument `withLoyalty`) (thanks to [TheDeviantCrafter on github](https://github.com/TheDeviantCrafter) and [Chaos02 on github](https://github.com/Chaos02))
- New: capsules are fire and lava proof, existing ones included (#123) (thanks to [TheDeviantCrafter on github](https://github.com/TheDeviantCrafter))
- New capsule tiers: amethyst and quartz (5), prismarine crystals (9) and netherite (13, the vanilla 13³ capsule); with mods: zinc and aluminum (3), osmium (5), brass (7), steel and uranium (9) (#120). Full table in `docs/RECIPES.md` (thanks to [Hastagaspatcho on github](https://github.com/Hastagaspatcho))
- New: translucent full deploy preview, which no longer hides what is behind it (#88). Water and stained glass in front of the preview still hide it (thanks to [vsarankinispo on github](https://github.com/vsarankinispo) and [Tajtaj888 on github](https://github.com/Tajtaj888))
- New: captured blocks are sucked into the capsule with a particle trail (#106). Client option `captureAnimation` in `config/capsule-client.toml` (default true). Captures of more than 4096 blocks or larger than 64 shrink as a box (thanks to [Thunderrock424242 on github](https://github.com/Thunderrock424242) and [KingOfTheGamesYT on github](https://github.com/KingOfTheGamesYT))
- New: claim mods can veto captures and deploys through their API (#91): Open Parties and Claims (NeoForge and Fabric) and Get Off My Lawn (Fabric) once per chunk or claim instead of once per block, Flan (NeoForge and Fabric) per block, and a placement check per block for the others (NeoForge placement event, Fabric Common Protection API); Flan and the placement check are asked once per chunk column for captures and deploys larger than the largest capsule obtainable in survival (the largest crafted tier plus `capsuleUpgradesLimit` × 2: 33 by default; a larger `capsuleUpgradesLimit` makes these per block checks costlier, see `docs/CLAIMS.md`). Protected blocks stay in the world on capture; a deploy or a blueprint undeploy touching a protected block is refused, with the claim message only (not "Can't undeploy"). A capture base acts as the player who placed it: the placer is saved in the capture base data (`placer`), and a base deployed from a capsule acts for the player who deployed it. Capture bases placed before 9.0 and dispensers can no longer act inside claims; re-place the base to give it an owner. Throws of a player who went offline or changed dimension are checked too. When a loaded claim mod cannot be checked (its API changed in a new version), captures and deploys are refused with a chat message and one error in the server log, instead of ignoring its claims (thanks to [jmadarg on github](https://github.com/jmadarg))
- New: Sponge v1 and v3 schematics and `.schem` files (the WorldEdit 7.3 default) can be used as templates; Sponge v2 entities and MCEdit chest item counts are read correctly (#70)
- New: REI and EMI show the capsule recipes and information pages, on NeoForge and Fabric. JEI shows the capsule recipes on Fabric too, and every viewer now shows the recovery and blueprint recipes
- Blueprint whitelist updated to 1.21.1 block entities: signs and hanging signs with their text, banners, heads, campfires, shulker boxes, ender chests, decorated pots, chiseled bookshelves, crafters... (#101). Inventories are never kept, and blueprint blocks no longer show content they lost (chiseled bookshelf books, lectern book, jukebox record, brewing stand bottles). Existing installs: delete `config/capsule/blueprint_whitelist.json` to get the new list
- The starter huts' axe item frame no longer covers the crafting table (#126). Existing installs: delete `config/capsule/starters` to get the new huts (thanks to [tayvill on github](https://github.com/tayvill))
- New: linked capsules tagged `templateShouldBeCopied` (`state:2`) get their own copy of the config template their `structureName` points at, like `/capsule giveLinked`, so that modpacks can craft reusable capsules of a template (KubeJS example in `docs/CAPSULE_FORMATS.md`). They used to deploy nothing. The copy is complete, inventories included; only templates under `config/` are copied; a missing or empty template is logged, the player told, and the capsule refuses to deploy. Leave out `sourceInventory`: it makes the capsule a blueprint, whose copy keeps only the whitelisted blocks without their inventories
- Fix prefab blueprint recipes refunding the wrong items when `prefab_blueprint_recipe.json` moves the ingredients, and shift-click crafting a blueprint, blueprint change or recovery recipe turning the source capsule into an extra empty or one-use capsule (#84) (thanks to [K4N0 on github](https://github.com/K4N0))
- Fix blueprints whose source template cannot be read being created empty without any message: the server logs the template and the searched paths, and the player gets an error (#124) (thanks to [Gebcrafter on github](https://github.com/Gebcrafter))
- Fix the recipe book unlocking the capsule and capture base recipes on the first item picked up: their advancements used an item predicate format that Minecraft 1.21.1 ignores. The capsule recipes now unlock with an ender pearl, the wooden capsule with planks, the capture base with a compass
- The server log now warns, for each prefab recipe, about the blocks its blueprints will lack because their block entity is not in `config/capsule/blueprint_whitelist.json` (modded machines, for example), and lists their NBT keys. Whitelist them with a `keepNBT` naming the keys their block entity needs to load: a block whitelisted without it is deployed with empty block entity data, which crashes some mods (Modular Machinery Reborn item buses need `ioType`)
- Fix blueprint undeploys destroying the items held by blocks that do not keep them in an `Items` list: lectern books, jukebox records, decorated pot items and mod inventories (Modular Machinery Reborn item buses...). The undeploy is refused while a block of the blueprint holds an item, whatever its NBT key; items in the NBT that `blueprint_whitelist.json` keeps (`keepNBT`) are part of the blueprint and do not count
- Fix server crash or kick with install paths containing reserved Windows names, e.g. Flatpak ATLauncher (#125) (thanks to [supC-dev on github](https://github.com/supC-dev))
- Fix furnaces dropping their stored experience on every capture (#122)
- Fix SecurityCraft blocks being captured by players who do not own them (#119) (thanks to [Servaris1111 on github](https://github.com/Servaris1111))
- Fix deploys floating above snow layers and grass (#116) (thanks to [Lothrazar on github](https://github.com/Lothrazar))
- Fix starter and reward capsules sharing block entity data with their template, which emptied Sophisticated Storage containers (#115) (thanks to [MythCracker on github](https://github.com/MythCracker))
- Fix "Invalid player data" disconnections with mods serializing loot tables (#109) (thanks to [MythCracker on github](https://github.com/MythCracker) and [WenXin20 on github](https://github.com/WenXin20))
- Fix infested blocks in the uncommon well loot capsule (#100) (thanks to [Cicopath on github](https://github.com/Cicopath))
- Fix the recall enchantment bringing capsules back before they could deploy (#98) (thanks to [KnightCa on github](https://github.com/KnightCa))
- Fix capsule throws being accepted by the server for non-instant capsules or out of reach positions (#91, part 1) (thanks to [jmadarg on github](https://github.com/jmadarg))
- Fix blind throws deploying one block above the ground (#89)
- Fix instant capsules that could not be undeployed after a relog or restart (#75)
- Fix blocks without item (potted plants...) being free in blueprints (#56)
- Fix capsules never appearing in dungeon loot on 1.21.1
- Fix the addon capsule recipes (tin, lead, silver...) showing without their ingot
- Fix a new capture base ignoring its first redstone signal
- Fix template files with uppercase letters or spaces disconnecting players on login, and `.nbt` names being cut
- Fix invalid ids in the `excludedBlocks` config crashing the game, and block tags in it being ignored
- Remove the 1.12 ids that match nothing on 1.21.1 from the `excludedBlocks` and `opExcludedBlocks` defaults: `superfactorymanager:`, `gregtech:machine`, `gtadditions:`, `mekanism:machineblock` and `mekanism:boundingblock` (Mekanism tags its blocks `c:relocation_not_supported`, excluded already). Only new installs get config defaults
- Fix `/reload` not refreshing templates on dedicated servers
- Harden the full deploy preview against crashes with modded blocks (Ad Astra, Integrated Dynamics, farmland, Mob Grinding Utils) (#117, #94, #76, #81); checked with Ad Astra, Integrated Dynamics and Farmer's Delight (thanks to [ERO-Dragon on github](https://github.com/ERO-Dragon), [KingOfTheGamesYT on github](https://github.com/KingOfTheGamesYT), [NukeShot58 on github](https://github.com/NukeShot58), [Rikamo1 on github](https://github.com/Rikamo1) and [Hastagaspatcho on github](https://github.com/Hastagaspatcho))
- The preview, capture zone wireframe and capture animation show with Iris shader packs (#69) (thanks to [Hastagaspatcho on github](https://github.com/Hastagaspatcho) and [MelaDogGames on github](https://github.com/MelaDogGames))
- Fix capsules held edge-on in first and third person
- Fix walls, fences, panes and other multipart blocks missing from the full deploy preview on NeoForge
- Fix a capsule showing the preview of the previously held capsule right after switching capsules
- Fix capture bases looking activated while no empty capsule is held
- Fix deploys of templates with item frames or paintings logging "Block-attached entity at invalid position"
- Fix capsule tooltips ending with a "Dyed" line (existing capsules keep it until dyed again)
- Fix chest boats and other container entities dropping their content when a deploy that failed is rolled back, a dupe (#113) (thanks to [Gunner76th on github](https://github.com/Gunner76th) and [Beard-Bois on github](https://github.com/Beard-Bois))
- Fix `/capsule exportHeldItem` and `/capsule exportSeenBlock` printing the pre-1.20.5 item syntax, which `/give` refuses
- `/capsule fromHeldCapsule` without a name names the reward after the label of the held capsule again
- Fix blueprints with a structure block asking for a structure block item holding its seed (`blueprint_whitelist.json`, new installs only)
- Fix the rotation message showing a circle instead of "⟳": it now says "Rotation: 90°"
- Remove the dead update checker URL (a warning on every NeoForge start)
- The prefab blueprint recipes sent to clients changed: clients and servers must run the same Capsule build
- Building needs Gradle running on Java 25 (Fabric Loom 1.18); Gradle downloads it when missing. The mod still targets Java 21

**1.21.1-9.0.117 : Bug fixes and code cleanup**

- Fix Capture Base not working as a dispenser (typed block entity lookup change in 1.21.1)
- Other code cleanup and performance improvements

**1.21.1-9.0.114 : Port to NeoForge 1.21.1**

- Port mod from Forge 1.20.4 to NeoForge 1.21.1
- Now requires NeoForge (Forge is no longer supported from this version)
- Requires Java 21

**1.20.4-8.0.BUILD_ID : Port to Forge 1.20.4**

- Port mod to Minecraft 1.20.4
- Fix dupe bug in boat or other ContainerEntities
- Fix JEI plugin compatibility
- Fix download template feature
- Fix rendering for blocks preventing recall and linked inventory
- Update tags to check for more excluded blocks
- Update the rare castle kit

**1.19-7.0.91 : Add yOffset nbt and withEnchantment option to command**

- Add a "withEnchant" option to /giveLinked command so that the capsule is given with recall enchant.
- Add a yOffset nbt option and a /setYOffset command to configure a deployment offset on a capsule (to be used by modpack makers).

**1.19-7.0.90 : Update capsule for capsule 1.19 on forge 1.19-41.0.17**

**1.16.5-5.0.76 : preview duration config and custom template load**

- Add a client configuration for capsule activation duration (duration of the preview when right clicking). Default unchanged 120 tick (6 seconds).
- Fix game won't crash anymore if a custom template cannot be looked up in file system.

**1.16.5-5.0.75 : Bug fixes**

- Fix the configuration file being regenerated and resetting changes in lists (Thanks to [StarDruid on curseforge](https://www.curseforge.com/minecraft/mc-mods/capsule?comment=266))
- Fix a crash when CapsuleItem.GetName() is called from server creating a incompatibility with InventoryPets (among others). (Thanks to [WenXin20 on github](https://github.com/Lythom/capsule/issues/53))

**1.16.5-5.0.73 : New preview renderer**

- Complete rework of the preview rendering: it should now be far more accurate.
- Add a config entry "allowMirror" to enable/disable mirroring (to prevent multiblocks from disfunctionning). Mirroring is still enabled by default. (Suggested by Golrith on Discord](https://discord.gg/pgfCwW9))
- Fix the castle kit (thanks to [Thanks to RageShadowolf on Discord](https://discord.gg/pgfCwW9))


**1.16.5-5.0.70 : Directional capture base**

- Capture Base are now directional and work as dispensers.
- New visual for capture base, it will continue pointing north
- Change the recipe of the capture base to be based on dispenser

**1.16.5-5.0.66 : The 1.16.5 beginning**

- Upgrade to 1.16.5
- Update all built-in templates (rewards, blueprints, startes). They are the same but recaptures in latest nbt format.
- Known issue/WIP: Capture base is now supposed to work as a dispenser but is still WIP

**1.15.2-4.0.60 : Fixes and tags**

- Add a new `capsule:excluded` tag for any mod to exclude blocks from being captured in capsules. Documentation on the wiki: https://github.com/Lythom/capsule/wiki/Getting-compatible-with-capsule#115-or-newer. [Thanks to Corail_31 on curseforge](https://www.curseforge.com/members/corail_31) for the suggestion and examples provided.
- Fix a bug where items could get empty nbt when being used in a crafting table, preventing them from stacking. [Thanks to Aeonian on Discord](https://discord.gg/pgfCwW9) the report with demo.
- Fix items that could still drop during a capture (including vanilla items not respecting their own rules)
- Fix a dupe bug with Corail Tombstone. Player graves are now excluded by tag and config. [Thanks to Naccodde on github](https://github.com/Nachodde) for reporting.
- Add tag support in capsule.cfg for excluded block configuration.

**1.15.2-4.0.52 : Preview performance improvement**

- Added a time budget limit to render the full preview. If the full preview cannot be consistantly rendered it will auto-switch to wireframe render which is a lot faster.

**1.15.2-4.0.51 : Improved preview and client-side download of template**

- Improved rendering: the full blocks are rendered in the preview and not only the wireframes
- New command ! /capsule downloadTemplate allows you download the template of the capsule you are holding in hand locally in <instance_folder>/capsule_exports. No permission is required to download template from a server as long as you have the capsule in hand and have previewed it once without deploying.
- Add new empty capsule recipes for some common modded ores (based on the one supported by thermal fundation). So you now get copper, invar, lumium, enderium and more recipes to craft empty capsules.
- Fix entities rotation we deploying (minecarts, items frames, armor stands, etc.)

**1.15.2-4.0.40 : The 1.15 Update**

Template from previous versions might (or might not) work ! There are some holes in the minecraft datafixer when upgrading structures 1.12 -> 1.15 so rememeber to do backups before you try =)

- Port capsule from 1.12 to 1.15, it was awfully long and painfull and I hope minecraft team calm down with breaking changes xD
- New FX for capture zone display
- Thank you [Zerus (on Discord)](https://discord.gg/pgfCwW9) for the help with testing!
- 1.15 Update details :
    - Update the TemplateManager storing logic to ensure vanilla structure blocks compatibility
    - Update config to match new system (from cfg to toml), the new `capsule-common.toml` config file should be even better and documented enough to be understood.
    - Update recipe registration, recipes should now be overridable using datapacks
    - Udpate recipes logic to match new interfaces and Serializer system
    - Update capsule item registration, rendering and logic for empty cpasules, linked capsule, blueprints, one-use and reward capsules
    - Update the prefab dynamic recipes system, it remains the same: put nbts in `config/capsule/prefabs` and enjoy the blueprint recipes being dynamically generated for you with matching template associated. Recipe template configurable in `config/capsule/prefab_blueprint_recipe.json`.
    - Update block registration, rendering and block-properties logic.
    - Update networking code
    - Update the command system to match reworked vanilla system
    - Update client/server logic
    - Update GUI code for relabelling capsules
    - Update rendering code to work with vanilla refactors
    - Update lang files to match new format
    - Update projet structure to match forge new expectations
    - Rename all variables that were renamed from forge and minecraft
- Some starters and reward templates broke so I updated them, tell me if some of them are still to be fixed! ([-> Discord](https://discord.gg/pgfCwW9))
    - Remove 3rd party blueprints (immersive ingeneering and addons) because they are not compatible anymore and most be redone
- Add licence.md, stating from the repository the project in licenced under MIT License terms (it was already stated in curseforge, no change here).
- Wrote (and went through) a full test campaign to ensure mod quality : https://github.com/Lythom/capsule/issues/33

**1.12.2-3.3.7 : Fix deployment can create network overflow**

- [Community report] Fix: deploying was flooding item nbt with occupiedPositions informations if a big capsule was deployed in dense non-air environment (ie. under water). This fix saves occupiedPositions in the template files instead of nbt data to prevent any network transmission of this data. [Thanks to Kazahm on Discord](https://discord.gg/pgfCwW9).
- [Community report] Allow whitelisted tile entities to be rotated in standard capsules. It uses the blueprint whitelist: `config/capsule/blueprint_whitelist.json`. See docmentation at https://github.com/Lythom/capsule/wiki/Modpack-making#whitelist). [Thanks to MFWalter on Discord](https://discord.gg/pgfCwW9).


**1.12.2-3.3.5 : Disable starters config**

- [Submissions] Add some player submissions as default loots! [Thanks Kam](https://github.com/Lythom/capsule/issues/18) for new loots, [Thanks Grade](https://github.com/Lythom/capsule/issues/16) for new starters, Thanks heaven_k for new loot.
- [Community suggestion] Add randomized starters. Default configuration is now to give a random starter instead of all starters in the folder. A new config entry as been added: starterMode which can take values "all", "random" or "none". Starters remains disabled if "starterTemplatesPath" configuration is empty. [Thanks to happybandit360](https://github.com/Lythom/capsule/issues/19)
- [Community report] Fix server crash when starter fail to be delivered to the player. [Thanks to LennartCockx](https://github.com/Lythom/capsule/issues/20)
- Fix blueprint undeploy sometimes not not matching properly when nbt is empty

**1.12.2-3.2.103 : Disable starters config**
- [Community report] Emptying "starterTemplatesPath" config value now disables starters. [Thanks to Boolyman](https://github.com/Lythom/capsule/issues/14) and [Thanks to TheQKnight](https://www.curseforge.com/minecraft/mc-mods/capsule?comment=157).


**1.12.2-3.2.102 : loot reward**

- [Community suggestion] Add configuration to force one-use capsules over precharged blueprint as dungeon chests loots. [Thanks to TheQKnight](https://www.curseforge.com/minecraft/mc-mods/capsule#c158).


**1.12.2-3.2.101 : recipe fix**

- [Community report] Fix "clear capsule" recipe that can make strange conversions. [Thanks to Ghoul-Generator](https://github.com/Lythom/capsule/issues/13).


**1.12.2-3.2.100 : Modpacker's daydream update**

First an update notice:
- some incompatible mods have been identified and added to configuration, please remove the `excludedBlocks` and `opExcludedBlocks` entries in your `config/capsule.cfg` so that they regenerates. Sorry gregtech machines, superfactorymanager and refined storage, you can't go into capsules.
- New loot included! Remove the `config/capsule/loot` folder to generate the new loots !

Now the cool stuff!
New options for modpack makers!
- You can give the player recipes for pre-configured blueprint.
    - Once the blueprint is crafted (ie. Immersive Engineering Arc Furnace blueprint), the player only have to gather the materials to be able to deploy the structure.
    - Rotation, mirror and undo are possibles so it makes it very easy to try and place correctly a multiblock.
    - Any structure can easily be added as pre-configured blueprint, recipes are generated automatically! See [https://github.com/Lythom/capsule/wiki/Modpack-making#add-a-preconfigured-blueprint](https://github.com/Lythom/capsule/wiki/Modpack-making#add-a-preconfigured-blueprint) for more information.
- You can give the player starter(s) preloaded caspule.
    - Default starter is a small house designed to serve as mobile base but it can be removed or changed. See [https://github.com/Lythom/capsule/wiki/Modpack-making#how-to-give-one](https://github.com/Lythom/capsule/wiki/Modpack-making#how-to-give-one) for more information.

Full changelist and fixes :
- Add rotation and mirror to standard capsule if their content support it (ie. basic block or whitelisted tile entity).
- Add starter capsule mechanic and a default starter.
- Add new loots ! Remove the `config/capsule/loot` folder to get the new ones !
- Add Loot now can be charged (pre-filled) blueprints instead of one use capsules.
- Add preconfigured blueprint recipes. Check JEI for blueprints ! Blocks used in the structure are given back.
- Add Immersive engineering, Immersive Tech and Immersive Petroleum multiblocks as preconfigured blueprint (only when the mod is loaded).
- Add a few vanilla based preconfigured blueprints.
- Add fluid support in blueprints (only through buckets for now).
- Add [giveBlueprint](https://github.com/Lythom/capsule/wiki/Commands#giveblueprint) command.
- Add [giveLinked](https://github.com/Lythom/capsule/wiki/Commands#givelinked) command.
- Add optional "playerName" argument to all relevant commands to give any kind of capsule to any player.
- Improve tooltip display for all capsules..
- Revert forge version dependency to latest recommended (14.23.5.2768).
- Blueprints capsule can now be crafted not only from standard capsule but also from reward, recovery and other blueprint capsules.
- Recovery capsule recipe is shapeless again.
- Improve JEI recipes and descriptions.
- Update excludedBlocks for newly discovered incompatibilities. please remove the `excludedBlocks` and `opExcludedBlocks` entries in your `config/capsule.cfg` so that they regenerates.
- Fix a bug where ":" in the label of a reward would mess the structure file location.
- Fix entity rotation (ie. item frames or armor stands)

**1.12.2-3.2.91 : Builder's daydream update**

New options for builders ! Blueprints makes it fast to build patterned constructions like bridges, walls, or dungeons with the ability to deploy a template using materials from chest or player inventory. The template can be rotated and mirrored to fit any situation !

* New type of capsule : the blueprint ! Allow to deloy several times the same template using materials from any kind of chest or from player inventory.
    * Blueprint copies the template of the capsule they are crafted with. Original capsule is not consumed.
    * Blueprint allows rotation and mirror of the structure using left click and sneak + left click.
    * Blueprint are recharged using left click in the air.
    * Last blueprint deployment can be undeployed as long as the blueprint is not recharged and the deployed blocks has not been modified.
    * Unlike standard capsules, blueprints are limited to non-entities blocks. Ie. torches, doors and redstone wires are allowed but chests, furnaces or paintings will be ignored in the blueprint template.
* [Community suggestion] Add particles on deploy and undeploy. https://github.com/Lythom/capsule/issues/9.
* [Community suggestion] Add optional "player" argument to fromExistingReward and fromStructure commands. It makes it possible to configure vending machines or structure blocks to give a specific template to a secific player. https://github.com/Lythom/capsule/issues/11.
* [Community suggestion] Players don't prevent deployment anymore, instead the player is teleported to the deployed structure nearest floor.
* Add a new starter capsule of size 1 that only requires wood to be used.
* Add new capsules sizes: 3 (iron), 5 (gold), 7 (diamond), 9 (obsidian) and 11 (emerald).
* Add instant mode for blueprints and capsules of size 1 : they continuously display content preview and deploy instantly on right click.
* Add recipe to clear a deployed capsule: deployed content stays in the world and the capsule become empty again.
* Improve preview of capsule deployment: deployment can be previewed from further away and similar blocks are displayed together.
* Fix capsule size configuration ignored. 0 or negative value will not correctly disable the capsule, and any positive integer will be used by the recipe.
* Migrate recipe system to 1.12 json recipes. It allows via resource pack to override or add recipes for empty capsules, upgrade ingrendients, recovery capsule, blueprint capsule.
* [Experimental] Add schematic support for reward capsules. You can creat reward from .schematic files in the reward folder.
* [Experimental] Automatically infer configuration for overridable blocks of other mods. Blocks whose name include "leave", "sapling", "mushroom", or "vine" will be automatically added to overrideable list.
* Raised the max capsule size hard limit to 255 (from 31). Default configuration allows capsules to be upgraded up to 31. It is not advised to go bigger since the performance hit for the server can be important, but it can be used to offer the player bigger structures as reward for example.
* Fix trying to undeploy near max height limit will correctly prevent deploy.
* Fix loot files name (lowercase only).
* Update JEI recipes and "information" tab for each kind of capsule.
* Update forge to 1.12.2-14.23.5.2781
* Update JEI API to 1.12.2-4.15.0.268

**1.12.2-3.1.68 : Important bug fix**

* Fix error when capsule thrown by non player entity (ex: dropper)
* Update forge to 1.12.2-14.23.3.2655

**1.12.2-3.1.63 : Water and loot fine tuning**

* New Water behaviour : Capsules now deploys on surface of water (or liquids), unless the thrower is immerged in the liquid itself.
* Add configurable loot tables. A new entry in the config file (lootTablesList) allows to configure where reward capsule will spawn.
* Remove gameplay/fishing/treasure from default loot tables (can be re-added trough config).

**1.12.2-3.1.57 : Chinese and Bug fixes**

* Add chinese translation (Thanks to 0nepeop1e)
* Fix a bug where the content of the capsule would not be saved if modified in another dimension
* Fix logic to load content from older version of structure blocks

**1.12.2-3.1.66 : template naming on linux servers**

It is required that template names are lowercase to work in a linux environment, this applies to all version of capsule.

* Change default templates names to be lowercased.
* Change Reward capsule to use capitalized file name as label. Ex: "small villager house.nbt" will give a "Small Villager House" capsule.

**1.12.2-3.1.48 : sound and Bug fixes**

Upgrading:
If you upgrade from an older version, you will not have loot in dungeon chest by default.
To get them back: remove `config/capsule.cfg` (to generate a new default config) and remove folder `/config/capsule/loot`.

* Add sounds for activation, deactivation, throw, deploy and undeploy actions
* Looting system change ! All loots from dungeon chests are now taken from /config/capsule/loot (and not more from the jar assets). The default loots or copied there the first time the folder are created.
* Fix excluded blocks (modded) that would not be actually excluded during capture

**1.12.2-1.5.39 : 1.12.2 Update**

* Update forge to 1.12.2-14.23.0.2550
* Update JEI API to 1.12.2-4.8.0.114
* new default path to capsule files in save folder : <worldsave>/structures/capsule (previously "/capsules")
* new default path to capsule files for loots : <jar>/assets/capsule/loot/ and <instance>/config/capsule/loot/ (previously "/capsules")
* new default path to capsule rewards <instance>/config/capsule/rewards (previously "/capsules")
* Recipes updates to use the new json system when possible. Warning: Size of capsules from crafting is now defined in the json recipe, not in the config.

**1.11.2-1.4.0 : 1.11.2 Update**

* Update forge to 1.11.2-13.20.1.2530
* Update JEI API to 1.11.2-4.5.0.294

**1.10.2-1.3.0 : The multiplayer friendly update**

* Add grieffing protection for bother capturing and deploying (check if the player could place / harvest block manually)
* Fix activated capsule being thrown by non-player (dispenser and dropper can now deploy an activated capsule)
* Improve previewed capsule throw trajectory
* Improve resilience: blocks crashing when manipulated will be ignore during the capture + error log but no crash or interruption of the capture

**1.10.2-1.2.0 : The Big 1.10.2 update : the modpack maker update : the Structure blocks update**

* Now uses structure blocks mechanics and file format to store capsule content.
* Compatible with structure blocks (a structure template can be converted into capsule and a capsule can be load from structure block).
* Add a preview of the future content deployment when the capsule is activated. Red wireframes indicates the deploy will fail.
* The capsule will always deploy exactly where is was previewed.
* Recipes tweaks, see NEI or wiki for new recipes (https://bitbucket.org/Lythom/mccapsule/wiki/Home).
* Visual changes on blocks and items.
* One use Loot capsules now appears in dungeon chests.
* Add tools for modpack makers. See https://bitbucket.org/Lythom/mccapsule/wiki/Modpack%20maker%20How%20To's.
* Fixes :
* Fix enchantment registring to match latest forge pratices.
* Fix preview rendering for capturing and undeploying
* Fix undeploying from another dimension

NOT BACKWARD COMPATIBLE with any previous version of the mod : backup, deploy all your capsule contents, and destroy all your capsules items before updating from a previous version.

**1.9.4-1.1.8 : BugFix fix**

* Fix #9 - Enchantment "Recall" not anymore present on every item whatever the config
* Default config now allow Recall only on capsules (see config file for more options)

**1.9.4-1.1.7 : Compatibility fixes**

* Fix #5 - Mod crashing when CapsuleItem.getItemStackDisplayName is called server-side

**1.9.4-1.1.6 : Update for 1.9.4 version of forge + JEI integration + new recipe**

* Update for forge 1.9.4 (thank you @Walter Daniel for the help =) )
* Add JEI integration with descriptions and special recipes (recovery, upgrade, clear)
* Add a new recipe to clear the content of a capsule (to allow upgrades and new recaptures of existing capsules)

**1.9-1.1.5 : Update for forge 12.16.1.1887**

* Update Capsule mod for forge 1.9 - 12.16.1.1887 (recommanded)

**1.9-1.1.4 : Transfer logic rework**

* Rework transfer algorithm to force transfer without block update logic being executed during the move
* Fixes bug with dependants blocks (torches on top of wall, doors powered by redstone) that would not be kept correctly during the transfer

**1.9-1.1.3 : Fix recovery capsule recipe**

* Fix recovery capsule recipe

**1.9-1.1.2 : Minor fixes**

* Transfert logic fix

**1.9-1.1.1 : Migrate to 1.9 + more configuration options**

* Update to minecraft forge 1.9
* Offhand currently not able to throw capsules
* Fix weird behaviour when teleporting to capsule dimensions with creativePlayer2CapsuleTP
* Visually lighten capsule dimension

**1.8-1.1.0 : Migrate to 1.8.9 + more configuration options**

* Add item "Capsule : overpowered" crafted with a nether star instead of ender pearl. Overpowered capsule as a different "excluded blocks" config (to allow more blocks to be captured).
* Add a recipe to upgrades empty capsules capacity (surround with 8 ender pearls). Number of upgrades can be configured, default 5.
* Add Configuration options for default capsules sizes


**1.8-1.0.3 : Bugfixes : capsule content messing up after server restart + network error with large payload**

* Fix : capsule content messing up after server restart (last available storage space was not retrieved correctly after server restart)
* Fix : network payload error with big custome capsules

**1.8-1.0.2 : Capsule labeling fix + configurable overridable and excluded blocks**

* Add overridable and excluded blocks in config files. You can now choose is you want this spawner to get captured =)
* Improve feedback when an entity prevent the capsule from deploying. Ex: "Can't deploy : <EntityName> in the way !"
* Fix label taking only the first letters when edited.
* Fix some block states (ie. some flowers) that would not get overriden on deploy and prevent the capsule from deploying.

**1.8-1.0.1 : Dedicated server fix + various bug fixes**

* Downgrade minecraftforge dependency to recommanded version (11.14.3.1450). Still compatible with latest version.
* Allow the mod to run on dedicated server
* Fix encoding for the capsule label quotes
* Fix mobs not preventing capsule to deploy

**1.8-1.0.0 : Initial release**

Items :

* capsule item (iron, gold and diamond)
* creative player2Capsule teleporter

Blocks :

* captures base
