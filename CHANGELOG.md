# Changelog

## Unreleased

- Phase 0: project structure in Plugin Hub layout (plugin at the repo root, `build=standard`, BSD-2 licence), separate
  Kotlin Wiki pipeline in `pipeline/` (throttled, cached), dataset v1 with stats and item flags for 5,318 equippable
  items, plugin that lists the gear you own (bank, inventory, worn) by slot, test guarding against Hub-forbidden APIs.
- Plan covers main and ironman accounts (all modes) and a community release on the Plugin Hub.
- Phase 1: dataset v2 (4,997 items; Leagues, Deadman, LMS, minigame and Echo copies removed).
  - Equip requirements from item pages, the skills' level-up tables, base items and a self-checking metal-tier rule.
  - Quests tied to items.
  - Where items come from: drops with chances, shops with prices, recipes.
  - 40 progression ladders: guide tiers plus 507 recommended-equipment tables combined by a Bradley–Terry fit; tool
    ladders for pickaxes, axes, felling axes and harpoons.
  - Curated tags: sets, slayer and undead gear, target-specific weapons, teleports, skilling outfits, special-attack
    weapons.
  - The pipeline checks itself and refuses to write a dataset that fails.
  - The plugin reads all of it in 62 ms using about 2 MB of heap.
- Phase 2: the engine.
  - Reads your account mode (main and every ironman mode; a setting can override it) and your real levels. It
    forgets both at the login screen.
  - Gives every item its purposes (combat style, melee attack style, prayer, tank, special attack, tool, outfit) and
    tags it with its place on a ladder, e.g. "Melee (slash) · Weapon · Mid 19/25". Items no ladder lists get an
    estimated tier.
  - Lists items made redundant by better ones you own and can wear, with the reason and how to get rid of them: GE
    for mains; alch or shop for ironmen; group storage for group ironmen; drop or store for untradeables. Items still
    needed to build something better are kept.
  - New curated tags: `charged` (an item that uses charges never retires a charge-free one) and `infernal`. Bronze and
    iron pickaxes are now on the pickaxe ladder.
  - The panel shows tiers and a "Could get rid of" list (the full UI comes in Phase 4).
  - Fixture banks (early, mid, late, skiller) are tested on every account mode. A 1,000-item bank is analysed in
    16 ms, and the dataset plus the engine use about 2.3 MB.
