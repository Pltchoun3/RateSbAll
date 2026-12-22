# Changelog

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
