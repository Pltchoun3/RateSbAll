# Rate

**A Hypixel SkyBlock tracker for Fabric: drop rates, profit and session history for Diana, slayers, fishing, mining and minions.**

Rate counts your kills, catches and drops while you play, shows them on a movable HUD, and saves every session so you can compare them later.

> **The in-game interface is currently in French.**

## Features

**Tracking**
- **Diana:** burrows, mobs, drops and Magic Find
- **Slayers:** bosses per hour, tiers, quest costs and net profit for each boss
- **Fishing:** sea creatures, treasures, shards, double hooks, loot share and bait used, by location
- **Mining:** Dwarven Mines, Glacite and Crystal Hollows kept apart. Ores, gemstones, commissions, powder. Corpses have their own profit, with the cost of their keys and waypoints in every mineshaft type
- **Party finder:** `/rpf`
- **Minions:** daily profit, storage and fuel, with a dedicated Inferno Minion calculator
- **Most profitable minion:** ranks all minions by daily profit for your tier, fuel, upgrades and island bonuses (average drops from Herodirk's Minion Calculator)
- **Dyes:** drop chance and progress based on your own kills

**HUD**
- Three independent parts (general, mobs, loot) that you can move, resize or hide
- Four styles, and a small cross next to each line to remove what you don't need
- Hidden automatically when you aren't doing a tracked activity

**Statistics**
- Graphs by session or by mayor, and a calendar view
- Hover a session, a mayor or a day to see its profit, mobs and drops
- Rebuild old sessions from your game logs, or export a report as an HTML page

**Extras**
- Rare drop animation, with a roulette for slayer drops
- Lootshare helper: outline (secured or not yet) and how many players have hit the mob
- Mobs & loots: every sea creature of a fishing place with its drops, your rates, prices, and per-mob visibility, chat message and sounds
- Sound manager: mute, replace or add sounds, including your own files
- Hide the "You caught a..." chat message for the sea creatures you choose
- Item prices from the Bazaar, Auction House, NPCs or your own values

## Installation

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.20.1 or newer for **Minecraft 26.2**.
2. Download [Fabric API](https://modrinth.com/mod/fabric-api) for the same version.
3. Download the Rate `.jar` from the **Releases** page.
4. Put both `.jar` files in your `mods` folder and start the game.

## Commands

| Command | What it does |
|---|---|
| `/rate` | Open the main menu |
| `/rate edit` | Choose a HUD, then move, resize and customize it |
| `/rate hud` | Show or hide the HUD |
| `/fr` | Sort your Hypixel friends into folders |
| `/rate testdye` | Preview the dye drop animation |
| `/rate prices` | Choose where item prices come from, or type your own price for any drop |
| `/rate dyes` | Open the dye calculator |
| `/rate import` | Rebuild past sessions from your game logs |
| `/rate export` | Create an HTML report |
| `/rate end` | End and save the current sessions |
| `/rate testupdate` | Preview the "out of date" message |
| `/rate testshuriken` | Tint every mob sky blue for 15 s, to check the shuriken color |
| `/rate testrare` | Preview the rare drop animation |
| `/rate testroulette [boss]` | Preview the slayer roulette |

## Good to know

- **No automation.** Rate reads the chat, menus and game state, then displays information. It does not click, move or play for you. It is not affiliated with or approved by Hypixel, so use it at your own risk.
- **Other mods' animations.** If they overlap with Rate's, you can turn off the rare drop effects of Skyblocker, CaribouStonks, SkyHanni, Feesh and RFU from Rate's animation screen ("Animations"). Nothing is changed unless you ask for it. Rate then edits only those settings in their config files the next time the game starts. The original files are backed up in `config/rate/sauvegarde-mods`.
- **Your data stays on your computer**, in `config/rate`. Rate goes online only to download prices, item and mayor data, and item textures, and to check the latest version on GitHub.

## Building from source

Requires JDK 25.

```
gradlew build
```

The `.jar` is created in `build/libs`. An experimental Minecraft 26.3 build is available with `gradlew build -Pmc=26.3` (output in `build-26.3/libs`).

## Credits

Day-old Bazaar prices: [SkyCofl](https://sky.coflnet.com).

- Item data from the [NotEnoughUpdates repository](https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO) (MIT)
- Fishing data checked against [SkyHanni](https://github.com/hannibal002/SkyHanni) and [Feesh](https://github.com/Sleepy-Panda/Feesh)
- Prices from the Hypixel API and moulberry.codes

## AI disclosure

Rate's code was written mostly with generative AI (Claude by Anthropic). The ideas, design choices and in-game testing are by the author.

Possible corpse spots come from the public data of [SkyHanni](https://github.com/SkyHanniStudios/SkyHanni-REPO). Commission places come from [Skyblocker](https://github.com/SkyblockerMod/Skyblocker).
