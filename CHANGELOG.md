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
