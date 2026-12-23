# Changelog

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
