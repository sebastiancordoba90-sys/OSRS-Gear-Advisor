package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Monster;
import com.gearadvisor.data.Slot;
import com.gearadvisor.engine.Dps.Style;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Your best set for a style from what you own and can wear: slot by slot, keep the item that raises average DPS most,
 * twice over (so the weapon and the rest settle together). A two-handed weapon empties the shield slot; a ranged
 * weapon brings the best ammunition it can fire.
 */
final class Loadouts
{
	static final int SLOTS = Slot.values().length;
	private static final Slot[] ORDER = {Slot.WEAPON, Slot.AMMO, Slot.HEAD, Slot.CAPE, Slot.NECK, Slot.SHIELD, Slot.BODY,
		Slot.LEGS, Slot.HANDS, Slot.FEET, Slot.RING};

	private final Style style;
	private final Combat combat;
	private final List<Monster> monsters;
	private final Map<Slot, List<GearItem>> owned = new EnumMap<>(Slot.class);

	Loadouts(Style style, List<GearItem> wearable, Combat combat, List<Monster> monsters)
	{
		this.style = style;
		this.combat = combat;
		this.monsters = monsters;
		for (GearItem g : wearable)
		{
			Slot s = slotOf(g);
			if (s != Slot.OTHER)
			{
				owned.computeIfAbsent(s, k -> new ArrayList<>()).add(g);
			}
		}
	}

	static Slot slotOf(GearItem g)
	{
		return g.slot == Slot.TWO_HANDED ? Slot.WEAPON : g.slot;
	}

	double dps(GearItem[] set)
	{
		return Dps.average(style, set, combat, monsters);
	}

	GearItem[] best()
	{
		GearItem[] set = new GearItem[SLOTS];
		double current = dps(set);
		for (int pass = 0; pass < 2; pass++)
		{
			for (Slot s : ORDER)
			{
				for (GearItem g : owned.getOrDefault(s, List.of()))
				{
					GearItem[] trial = with(set, g);
					if (trial == null)
					{
						continue;
					}
					double d = dps(trial);
					if (d > current + 1e-9)
					{
						set = trial;
						current = d;
					}
				}
			}
		}
		return set;
	}

	/**
	 * The set with g in its slot. A two-handed weapon empties the shield slot; a one-handed weapon replacing a
	 * two-handed one gets your best shield back; a ranged weapon gets the best ammo you own for it. Null when g can't
	 * go in (a shield beside a two-handed weapon).
	 */
	GearItem[] with(GearItem[] base, GearItem g)
	{
		Slot s = slotOf(g);
		GearItem weapon = base[Slot.WEAPON.ordinal()];
		if (s == Slot.SHIELD && weapon != null && weapon.slot == Slot.TWO_HANDED)
		{
			return null;
		}
		GearItem[] set = base.clone();
		set[s.ordinal()] = g;
		if (s == Slot.WEAPON)
		{
			if (g.slot == Slot.TWO_HANDED)
			{
				set[Slot.SHIELD.ordinal()] = null;
			}
			else if (weapon != null && weapon.slot == Slot.TWO_HANDED)
			{
				refill(set, Slot.SHIELD);
			}
			if (style == Style.RANGED)
			{
				refill(set, Slot.AMMO);
			}
		}
		return set;
	}

	/** Puts the owned item that gives the most DPS in this slot (or leaves it empty). */
	private void refill(GearItem[] set, Slot s)
	{
		set[s.ordinal()] = null;
		double best = dps(set);
		GearItem pick = null;
		for (GearItem g : owned.getOrDefault(s, List.of()))
		{
			set[s.ordinal()] = g;
			double d = dps(set);
			if (d > best + 1e-9)
			{
				best = d;
				pick = g;
			}
		}
		set[s.ordinal()] = pick;
	}
}
