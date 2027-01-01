# Changelog

## 1.0.1

Moving a world to a newer Minecraft no longer costs your villages anything. Make the move with this version of the mod, and not with an older one.

- Fixed villages being forgotten when a world moves from Minecraft 1.20.1 or 1.21.1 to 26.x. They keep their name, families, ages, savings, houses and building sites, and remember what you did for them. This works in every dimension.
- Fixed families losing what they had outside their chest when a world moves from 1.20.1 to a newer Minecraft. 7 emeralds became 1.
- People who are on their way to another village during the move now arrive with everything they had.
- Fixed guards from a 1.20.1 world getting their extra health and armor twice on newer versions.
- Fixed villagers who fall into a pond swimming on the spot, sometimes for days. They now swim about as fast as they walk. Water that flows still takes them along as before.
- If you remove a mod, a family that owned something from it only loses that, and not the rest of what it had outside its chest.
- Worlds that have already moved to 26.x with 1.0.0 keep the villages they have now.

## 1.0.0

The first public release.

- Villagers form families, live in houses that fit them, fall in love, have children and grow old.
- Farmers and fishermen really work, and families trade with each other at market stalls for emeralds.
- Homeless villagers build houses, and add floors when the village is full.
- Guards patrol at night, newcomers move in, and villages remember what you did for them.
- For Forge, NeoForge and Fabric, on Minecraft 1.20.1, 1.21.1, 26.1.2, 26.2, 26.3 and 26.4.1, all with long-term support.

### Since the 0.7.0 test build

- The settings are now in `config/bellstead.toml`. Changes to that file are picked up while the game is running.
- Worlds and settings from 0.7.0 are carried over the first time you start them (NeoForge 26.3 and later).
- Fixed a rare crash when a fisherman was looking for a good spot.
- Fixed farmers sometimes sowing wheat where carrots had been, or the other way around.
- Fixed some new houses having one bed less than their owners needed for a child, depending on which way they faced.
