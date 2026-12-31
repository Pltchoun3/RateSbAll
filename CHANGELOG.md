# Changelog

## 1.13.1

### Changed
- **Info on the boss:** the text now stays stuck to the mob, gets smaller with distance, and has no background.

## 1.13.0

### Added
- **Slayer stages:** the boss HUD lists every stage of your boss. The current one shows what is left: hits out of the total for a Voidgloom shield (`42/100 hits`), or the health before the next stage. Covers Voidgloom, Inferno, Sven, Tarantula, Atoned Horror and Riftstalker, plus the BOOM and enrage timers of the Revenant.
- **Info on the boss:** health, stage and what is left before the next one are written on your boss itself (hits of the Voidgloom shield, laser, glyph, Inferno attunement, BOOM timer...). Your minibosses and demons show their health or shield too.
- **Dye HUD:** when a slayer dye is your RNG Meter drop, the big number and the bar show how full the meter is. The drop chance is the thin bar below, and stays in the dye screen.
- **Hide other mobs:** a button in the slayer help stops drawing other mobs and other players' bosses while your boss is alive. Your boss, its wolves, demons and hatchlings, and your minibosses stay visible.

### Fixed
- **Slayer outlines:** only your own boss, demons and minibosses are outlined. Another player's Inferno boss could be taken for one of your demons.
- **Slayer dyes and the RNG Meter:** Rate only learned your selected drop from the chat message, so a drop picked before installing Rate was ignored and the dye chance was too low. It is now also read when you open the RNG Meter or Slayer menu. The RNG text in the dye HUD is no longer cut off.
- **Shuriken:** the mark is also recognized when the game writes it with the Magic Find icon of the SkyBlock resource pack. `/rate testshuriken` tints every mob for 15 seconds to check that the color works.

## 1.12.0

### Added
- **Shuriken:** a mob hit by an Extremely Real Shuriken is tinted sky blue, everywhere (fishing, slayers, Diana). The green or red loot share outline stays on top. Switch in "Mobs & lootshare".

### Fixed
- **Loot share with a Dreadlord Sword:** its skulls did not count for you when other players were around the creature, so it stayed red. The same goes for other weapons whose right click shoots at one target (Witherlord Sword, Livid Dagger, Frozen Scythe, Flower of Truth, Runic Staff...).
- **Loot share with Blaze armor:** the aura sometimes stops hitting for a while even though you wear the armor. Creatures stayed green and you were counted in `[6/6 LS]` although you got nothing. Rate now notices that the loot share messages stopped, turns them red again and shows a warning (switch in "Mobs & lootshare").

## 1.11.0

### Added
- **Slayer help:** a colored line goes from your crosshair to what matters: fire pillar, Inferno demons, possessed wolf (Sven V), Tarantula eggs, Yang Glyph, Nukekubi heads, minibosses and your boss. If it is behind you, the line shows which way to turn. As with the boxes, only things you can see are marked. Three switches in the slayer help settings.

### Fixed
- **Sven Packmaster tier V** was missing for the Celeste Dye (1 in 100,000).
- **Slayer tiers were often wrong:** a tier V Sven counted as IV and an Inferno IV as II. The tier now comes from the boss itself. Bosses you already counted are corrected once from your game logs.
- **Slayer profit:** quest costs follow the right tier, a boss that comes back from a cocoon is no longer charged a second quest, and Aatrox's "Slashed Pricing" is applied by itself to the sessions of his term.
- **Profit graph:** losses are drawn below zero in red. Sessions imported from logs are gray, because the game logs do not say what went into your sacks: their real profit is higher.
- **Fishing:** loot shares, shards and rare drops received in the minute before your first catch now count in the session.
- Reading old game logs no longer floods `drops_log.txt` with past drops.
- The dye chance of a slayer now counts your bosses of every tier, each with its own rate.

## 1.10.1

### Added
- **Fire pillar marker** (Inferno): a big box on the pillar as soon as it spawns, with the time left and the hits needed. If it is not on your screen, an arrow shows which way to turn. The alert now comes when it spawns.

## 1.10.0

### Added
- **Mining info HUD:** commissions, mineshaft pity and its chance, last mineshaft, entrance cave-in timer, cold, pickaxe ability, current event and Sky Mall. Each line can be turned off.
- **On-screen mining alerts** with a sound: mineshaft found, Suspicious Scrap, Golden and Diamond Goblins, commission done, events, ability ready and cold.
- **Commission places** in the Dwarven Mines and the Glacite Tunnels, and emissaries when a commission is done.
- **Fetchur and Puzzler** answers.
- All of the mining options are in Mining, "HUD, alerts & helpers".
- **Sounds by activity:** the sound manager now sorts every sound you hear by what you are doing (fishing, mining, farming, foraging, Diana, slayers, dungeons, combat, menus) and by place, then by who makes it: you, a mob, the blocks. Mute, replace or adjust a sound in one place only, or turn off a whole place. What you already heard is sorted too.
- **Every sea creature is in the sound manager**, even those you have not heard yet, with all the sounds it can make. You can mute them in advance.
- **Party alert (fishing):** a big "Hub Guardian - Hescong" on screen when someone in your party catches a big sea creature. It reads the announcements of every mod in party chat, and the bobbers near you.
- **Health bars** for legendary and mythic sea creatures, with who caught it and a check mark when your loot is safe. Both are in Fishing, "Mobs & lootshare".
- **Dyes follow what you do:** the dye HUD shows the dyes of your current activity (Revenant: Matcha, water fishing: Aquamarine and Treasure, Garden, dungeons...). Your own list is shown when nothing matches. You can turn it off in the dye screen.
- **The right stat for each dye:** the dye screen shows Magic Find for mobs, Overbloom for crops and pests, or neither. Magic Find now counts for the Pelt Dye.
- **Dyes are grouped** by how you get them: fishing, slayers, Diana, mining, Garden...
- **Vincent's boosts are filled in by themselves** every SkyBlock year, from the Hypixel SkyBlock Wiki, or from his menu if you open it.
- **Slayer helper** for all six slayers: a HUD with your boss's health, phase, time and best time, big on-screen alerts, and outlines on your boss and minibosses (only when you can see them).
  - Inferno: the shield of the boss and demons, the right dagger to use, fire pillars and fire pits.
  - Sven V: the possessed wolf, Bloodfrenzy and when it is vulnerable. Pups for the other tiers.
  - Voidgloom: hit shield, laser timer, Yang Glyph timer and position, Nukekubi heads.
  - Tarantula: eggs to shoot and hatchlings. Revenant V: BOOM. Riftstalker: Twinclaws, Mania and Steak Stake.
  - Everything can be turned off in Slayer, "Boss helper".
- **Duplicates in other mods:** every category has an "Other mods" button. It lists what SkyHanni, Skyblocker, SkyOcean, Skysoft, CaribouStonks, Feesh, RFU, SBO, DyeAddons and Enhanced Sound Control already do like Rate, with a switch for each mod. Nothing is turned off unless you click. Changes apply the next time you start the game, and Rate can put everything back.

### Fixed
- The sound manager showed sounds as on when they were muted everywhere. It now says how many are muted, and one button turns them back on for the current activity only.
- Corpse boxes of the last mineshaft stayed on screen after going back to the Base Camp.

## 1.9.0

### Added
- **Party finder: `/rpf`.** List your party for Diana, fishing, mineshafts, mining, slayers or anything else, with a message, a minimum level and a minimum rate per hour. Players ask to join and you invite them with one click. Rate never sends an invite by itself. The party server is not online yet: until then, `/rpf` says so.
- **Mineshafts:** Rate recognises every mineshaft type and counts them. Coloured boxes show the possible corpse spots of that type, and disappear once you see there is nothing. A corpse is only marked when you can really see it.
- **Party waypoints:** positions sent in party chat become waypoints. One click (or `/rate share`) sends yours. Rate players in the same mineshaft share the corpses they find without using the chat.
- **Mining tracker**, with one tracker per place: Dwarven Mines, Glacite (tunnels and mineshafts) and Crystal Hollows. The place is read from the scoreboard, so the Dwarven Mines and the Glacite never mix. Ores and gemstones from your sacks, commissions, powder, profit per hour, graphs and calendar.
- **Corpse tracker** with its own sessions and profit, separate from mining: how many of each type, their loot, the cost of the keys, keys saved by Resourceful, and the profit per corpse.
- Fossils, Crystal Nucleus runs and lockpicked chests are counted too. A Suspicious Scrap used in the excavator is taken off the profit.
- **Every dye that can drop** is now in the calculator and the HUD (36 dyes). Rate counts them from your trackers, the Bestiary or the chat. For the few it cannot see (potions, secrets, runic mobs...), type your own number.
- **Lootshare player counter** next to the name of a sea creature: `[3/5 LS]` means 3 players have hit it, out of 5 in range (30 blocks). It counts the player who caught it, visible hits, abilities (from the health the mob loses) and Blaze armor auras. The others are an estimate, since the game does not give their damage. Off, all, epic+ or legendary+ in "Mobs & lootshare".
- **Shurikens in the costs** of every tracker (fishing, Diana, slayers): Rate counts the ones you really throw and takes them off the profit.
- **New drops and sea creatures show in bold** for 5 seconds in the HUD, even when the item is below the visible list.
- **Wild Strawberry Dye** counts the mature crops you break, and Vincent's visits. You can type the number you already had.
- **Brass Dye** reads the visits the game already counts: open the Visitor's Logbook once for all your past visits. Accepted or refused, a visit counts.
- **Overbloom** is read from the chat and used for the Wild Strawberry and Dung dyes.
- You can set how many of each dye you own in the dye screen. Dyes noted in DyeAddons are picked up once.

### Changed
- **HUD positions are saved per place:** Hub, Crimson, Glacite, corpses, Diana... each keeps its own layout (columns, sizes, dye HUD). A new place starts with the layout of the last similar one. "Copy to other places" in `/rate edit` uses one layout everywhere.
- **The HUD follows what you are doing:** only the current activity is shown. Mining starts its session as soon as you break blocks, without waiting for the sacks message.
- **Dyes show the right unit**: treasures, corpses, commissions, dice... instead of "kills" everywhere. Magic Find and Looting no longer count for dyes that do not come from a mob.
- **Inferno Minions:** Capsaicin Eyedrops are now taken off the profit, one per day for each minion on Hypergolic fuel. You can type your own price with the fuel prices.
- Slayers: "Shurikens per boss" is only used for bosses done before this version.

### Fixed
- A dye dropped with no session running (Garden, dungeons...) was not counted.
- When a sack turned 160 Enchanted Raw Cod into Enchanted Cooked Cod (or any enchanted item into its next form), the next drops of that item were ignored. They are now counted correctly.

## 1.8.0

### Added
- **Mobs & loots**, a new button for every fishing place. All the sea creatures of the place, from the rarest to the most common. Click one to see its drops: how many you got, your rate, the base chance, and the price and animation settings.
- On each sea creature: visible to all or "in party: mine only", chat message on or off, sounds on or off.
- A **Treasures** tab with the outstanding, great and good catches, the normal catches and the junk of each place.

### Changed
- **Rates are shown in %** instead of 1/X, in the HUD, the screens and the HTML report.
- **Right-click to delete a session or a day.** A left click no longer does it.
- **Game sounds** are easier to read: "Zombie · hurt" instead of `entity.zombie.hurt`, a button to listen to each sound, an on/off switch on each line, and filters (mobs, you, blocks, others). A new button clears the list and keeps your settings.
- "Profit & baits" is no longer in each fishing place. It is still in the Fishing menu, under "Profit & costs".

## 1.7.3

### Changed
- **Session and calendar details:** a new line shows the profit per hour if you craft nothing, right above the one with Whale Boxes, and how much the craft adds.

## 1.7.2

### Changed
- **Commands work however you type them:** capitals (`/RATE Edit`), accents, extra spaces or words, short forms (`/rate min`) and typos (`/rate edti`) all run the right command. An unknown one opens the menu instead of an error. `/rate reset` and `/rate end` are never run on a guess.

## 1.7.1

### Added
- **Out of date warning:** when you join Hypixel with an old version of Rate, a big message in the chat gives your version, the new one and a link to download it. Nothing is downloaded by itself. Try it with `/rate testupdate`.

### Changed
- **English is now the default language.** If you had left the language on Automatic, it switches to English once. You can change it with the gear at the top right of `/rate`.

## 1.7.0

### Added
- **English and French.** Click the gear at the top right of `/rate` to choose. By default Rate follows the language of your game.
- **Version check:** the `/rate` menu shows your version and the latest one on GitHub, with GitHub and Discord buttons. Nothing is downloaded by itself.
- **`/rate edit` starts with a menu:** choose Diana, Slayers, Fishing, Dyes, Minions, Animations or the options bar, and only that HUD is shown while you edit it.
- **Background per HUD:** turn it on or off and set its opacity separately for Diana, Slayers, Fishing, Dyes and Minions.
- **AFK warning:** after 15 seconds without moving or doing anything, the background of the HUDs turns transparent red. Without a background, the text turns red.
- **Calendar and session details:** two new lines for fishing, the profit per hour with the Whale Bait boxes you could craft, and the same without Water Hydra Heads.
- A "Whale Box" button above the Loot column to count the craft or keep the ingredients.

### Changed
- Mobs are listed from the rarest to the most common, in the HUD and in the session details.
- **Most profitable minion uses yesterday's Bazaar prices** (sell orders by default), so a price spike no longer changes the ranking. Data: [SkyCofl](https://sky.coflnet.com). When too few players buy an item, the part your sell orders can't sell is counted as instant sell.
- When you fish in another place, only the current place stays on the HUD.
- The session timer is now on the right of the HUD, bold and bright.
- A line moved to another column lines up with it instead of making the window wider.
- When you move a sea creature by hand, the whole list keeps that order.

### Fixed
- **Absurd minion profits (58M a day for a Diamond Minion):** blocks that aren't sold on the Bazaar were valued with an Auction House price. They now use the NPC price.

## 1.6.0

### Added
- **Most profitable minion** (button in the Minions menu): ranks every minion by daily profit for your own setup. Pick the tier, fuel, both upgrades, storage, hopper, how often you collect and how you sell, or let Rate find the best fuel and upgrades for each minion. External bonuses are included: beacon, Scorched Power Crystal, Mithril Infusion, Free Will, Postcard, crystals, Potato accessories, pets and the mayor. Click a minion to see the details. Rate also compares the tiers: what each one costs to craft, what it earns and how long it takes to pay for itself. "Le plus rentable" picks the best tier for the number of days you choose. Fuel can be limited to the ones that last 24 hours or more, or forever.
- **Drag and drop in the HUD:** in your inventory or in the HUD editor, drag a line (Profit, a sea creature, an item...) higher or lower, or into another column. "Ordre d'origine" puts everything back. Drag the title of a column to move the whole column. Outside the general column, Profit always stays on the last line.
- **Real profit with Whale Bait boxes:** when the session dropped everything needed for a Box of Whale Bait, the Loot column shows how many you can craft. The profit uses the best sell order, the box or its 160 Whale Bait, if it beats selling the ingredients. The ingredients used are removed from the list. It can be turned off in the fishing costs screen.
- **"Tout" in the Fishing menu:** rates, loot, charts and profit of all your fishing sessions, from every place together.

### Changed
- Sea creatures in the HUD use the color of their rarity.

### Fixed
- Wrong speed of the Fishing Minion X and XII.

## 1.5.1

### Fixed
- **Drops listed twice, without a price:** RiccioFishingUtils rewrites rare drops as "Deep Sea Orb ... (Took 24 catches, ...)" and Rate counted that copy as another item. It is now ignored, and past sessions are cleaned up. A dye that was only saved under such a name gets its real name back.
- The "other items." line of the sack messages is no longer counted as an item.

## 1.5.0

### Added
- **Spooky category** in the Fishing menu: rates of the Spooky Festival sea creatures and loot, from all your fishing places together. It is a view, so nothing is counted twice.

### Changed
- **Classic sea creatures** (Squid, Sea Witch, Catfish...) now count in the tracker of the place where you are fishing, instead of a second "Eau" tracker. Past sessions that were split in two are merged, after a backup.

### Fixed
- **Dyes not counted:** the game announces a dye with "WOW! ... found a Midnight Dye!" and no "RARE DROP!". Your own dyes are now counted from this message.
- **Outline in third person (F5):** creatures hidden from the camera no longer get an outline, and the outline no longer turns white.

## 1.4.0

### Added
- **Spooky Festival:** Scarecrow, Nightmare, Werewolf, Phantom Fisher, Grim Reaper and Jumpin' Jack now count in the tracker of the place where you are fishing (Hub, Mines...), with their loot, instead of a separate tracker.
- **Midnight Dye** in the dye tracker, with the chances of the Spooky sea creatures.
- **Frozen Blaze and Blaze armor:** the damage of the aura now counts for loot share.

### Fixed
- **Loot share outline on cocoons:** when someone else cocoons a sea creature that you caught, it is no longer shown as yours when it comes out.
- **Hitting a creature from a cocoon:** it now turns green once you have dealt enough damage, like any other sea creature, since the game does give loot share for it.
- **Your catch shown in red:** when a cocoon was close to your bobber, a sea creature that you had just caught could be taken for the one coming out of the cocoon. The same fix applies to creatures caught by other players.
- **Water Hydra and Hub Guardian turning green too early:** on creatures that lose one health point per hit, a damage number alone no longer counts. The creature must actually lose health from your hit.
- **Missing outline:** a sea creature that is partly hidden (leaves, a corner, a low wall) now gets its outline as soon as any part of it is visible. Creatures fully behind a wall still have none.

## 1.3.3

### Fixed
- **Loot share outline:** each catch was counted twice when another mod rewrites the catch message, so a friend's sea creature could take the extra one and turn green. A catch now counts once.
- Aiming at a sea creature next to another player no longer counts as a hit. Melee hits, bow shots and abilities with a damage message still count.

## 1.3.2

### Fixed
- **Loot share outline when fishing side by side:** a sea creature caught by a friend next to you is no longer taken for yours. Rate now also checks whose bobber was reeled in when the creature appeared.

## 1.3.1

### Fixed
- **Loot share outline turning green by itself:** hits from other players are no longer counted as yours. Only the mob you actually hit counts, and when both the lost health and the damage number are visible, the smaller one is used. A bobber floating next to a mob no longer counts as a hit.
- **Double hooks in a crowd:** your catches are now matched to the sea creatures that appeared at your bobber, not to the first one with the same name.

## 1.3.0

### Added
- **Friend folders:** `/fr` opens your Hypixel friend list, sorted into folders you create. Opening it checks who is online with a single `/friend list`. The first time, click to read the other pages one at a time; Rate never sends commands in the background. Each friend has an "Inviter" button to invite them to your party. Online status then stays up to date on its own, from chat messages and the player list.
- **Loot share outline:** sea creatures get a green outline that follows their shape once you have dealt 1% of their max health and are within 30 blocks, and a red one until then. It is never visible through walls. Mobs that hatch from a cocoon are green if they are yours and red otherwise. Mobs that split (Magma Slug, Water Hydra) keep their outline.
- **Pause and reset per column:** each HUD part has its own pause and reset buttons in the inventory. Your session history is always kept in full.
- **Hide sea creatures:** choose which sea creatures become invisible (never, in a party, or always). Your own catches can stay visible.

### Changed
- Dyes no longer use the slayer roulette. They have their own animation slot with its own position, size and length (10, 15 or 25 seconds).
- The dye animation now shows a real 3D model that spins, and ends with a firework finale.

## 1.2.0

### Added
- **Your own prices:** type your price next to any drop in the price screen. Leave it empty to go back to the automatic price.
- New "Tous" (All) tab listing every drop, including minion items.
- **Edit the HUD from your inventory:** each part has its own buttons to move and resize it, and a cross next to every line to remove it (the cross next to the title removes the whole part). Anything you removed can be restored from the same place.
- **Dye drop animation:** the dye pops up and spins while fireworks in its color go off behind it. Every dye drop now plays it. Try it with `/rate testdye` or `/rate testdye <dye>`.
- **Add or remove loot by hand:** the "± Objets" button above the loot list lets you correct the count of any item in the current session.

### Changed
- Every number in the HUD is now aligned in columns.
- The HUD options bar in the inventory is much smaller. Click the period or the sort order to switch to the next one. In `/rate edit`, drag the bar to move it and scroll on it to resize it.
- Loot names now use the color of their rarity, and prices are aligned on the right.
- During a session, the HUD now stays visible behind menus (SkyBlock Menu, Bazaar...). It only hides in storage: chests, ender chest, backpacks and minions.
- Rate no longer turns off the drop effects of other mods by default. You can turn off each mod from the animation screen. If an earlier version already turned them off for you, they stay off.

### Fixed
- The clickable HUD now works with Skyblocker's inventory (equipment slots). Rate treated it as a chest, which could also make it miss drops that have no chat message.

## 1.1.0

### Added
- **Animation sound switch:** in `/rate edit`, select the "Animation" box to turn the roulette and drop sounds on or off.

### Other
- The full source code and the MIT license are now available in the repository.

## 1.0.0

- First public release: Diana, slayer, fishing and minion tracking, movable HUD, session statistics, drop animations and sound manager.
