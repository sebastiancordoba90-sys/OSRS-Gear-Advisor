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
	/** {@link #owned} without loose void pieces: what the slot-by-slot search tries. */
	private final Map<Slot, List<GearItem>> search = new EnumMap<>(Slot.class);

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
		owned.replaceAll((s, list) -> undominated(list));
		owned.forEach((s, list) ->
		{
			List<GearItem> l = new ArrayList<>(list);
			l.removeIf(Loadouts::loose);
			search.put(s, l);
		});
		List<GearItem> feet = search.get(Slot.FEET);
		if (feet != null && !combat.bareFloor && !monsters.isEmpty() && monsters.stream().allMatch(m -> m.hotFloor)
			&& feet.stream().anyMatch(g -> Dps.HEAT_BOOTS.contains(g.name)))
		{   // Karuulm's floor: other boots do nothing at all there, so the search would never get going with them
			feet.removeIf(g -> !Dps.HEAT_BOOTS.contains(g.name));
		}
	}

	/**
	 * Drops gear another item in the slot beats or equals on every offensive bonus of this style, doing the same kind of
	 * job ({@link #kin}): it can never be in the best set. Items with an effect tag (salve, slayer helmet, void, sets,
	 * banes) are always kept.
	 */
	private List<GearItem> undominated(List<GearItem> list)
	{
		List<GearItem> out = new ArrayList<>(list.size());
		for (int i = 0; i < list.size(); i++)
		{
			GearItem a = list.get(i);
			boolean beaten = false;
			for (int j = 0; j < list.size() && !beaten && a.tags.length == 0; j++)
			{
				GearItem b = list.get(j);
				if (i != j && kin(b, a) && covers(b, a) && (!covers(a, b) || j < i))
				{
					beaten = true;
				}
			}
			if (!beaten)
			{
				out.add(a);
			}
		}
		return out;
	}

	/**
	 * Whether b can stand in for a wherever a goes: armour always; ammo of the same class and tier (so it fits the same
	 * weapons); melee weapons of the same type, speed and hands. Ranged and magic weapons never (ammo fit and built-in
	 * spells decide those), nor Osmumten's fang.
	 */
	private boolean kin(GearItem b, GearItem a)
	{
		Slot s = slotOf(a);
		if (s == Slot.AMMO)
		{
			String n = a.name.toLowerCase(), m = b.name.toLowerCase();
			return Engine.ammoClass(a).equals(Engine.ammoClass(b)) && Dps.arrowTier(n) == Dps.arrowTier(m)
				&& Dps.boltTier(n) == Dps.boltTier(m);
		}
		if (s == Slot.WEAPON)
		{
			return style == Style.MELEE && a.slot == b.slot && a.speed == b.speed && a.style.equals(b.style)
				&& !a.name.startsWith("Osmumten's fang") && !b.name.startsWith("Osmumten's fang") && b.tags.length == 0;
		}
		return true;
	}

	/**
	 * Whether g (giving DPS d) should take the slot from now (giving current): more DPS, or the same DPS and better
	 * stats for the style, or the same DPS into an empty slot. A max-hit step can make +2 strength worth nothing against
	 * one monster; the slot still shows what you'd wear, not an empty space an upgrade seems to fill.
	 */
	private boolean better(double d, double current, GearItem g, GearItem now)
	{
		if (d > current + 1e-9)
		{
			return true;
		}
		if (d < current - 1e-9)
		{
			return false;
		}
		if (g.hasTag("slayer-task") || g.hasTag("undead"))
		{
			return false;   // worn for its effect: a slayer helmet off task (at Corp) or a salve off undead does nothing
		}
		if (blessing(g) && blessing(now))
		{   // free to choose: Rada's over a god blessing (same prayer, no god to keep happy); GWD is the Wiki's call
			boolean rg = g.name.startsWith("Rada's"), rn = now.name.startsWith("Rada's");
			return rg != rn ? rg : g.prayer > now.prayer;
		}
		double sg = Roles.styleScore(g, style.key), sn = now == null ? 0 : Roles.styleScore(now, style.key);
		if (Math.abs(sg - sn) > 1e-9)
		{
			return sg > sn;
		}
		return g.prayer > (now == null ? 0 : now.prayer);   // a blessing in an ammo slot nothing else uses
	}

	/** Whether b's offensive bonuses for this style are all at least a's. */
	private boolean covers(GearItem b, GearItem a)
	{
		switch (style)
		{
			case MELEE:
				return b.atk[GearItem.STAB] >= a.atk[GearItem.STAB] && b.atk[GearItem.SLASH] >= a.atk[GearItem.SLASH]
					&& b.atk[GearItem.CRUSH] >= a.atk[GearItem.CRUSH] && b.str >= a.str;
			case RANGED:
				return b.atk[GearItem.RANGED] >= a.atk[GearItem.RANGED] && b.rstr >= a.rstr;
			default:
				return b.atk[GearItem.MAGIC] >= a.atk[GearItem.MAGIC] && b.mdmg >= a.mdmg;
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
				for (GearItem g : search.getOrDefault(s, List.of()))
				{
					GearItem[] trial = with(set, g);
					if (trial == null || s == Slot.AMMO && !Upgrades.fits(trial, g))
					{
						continue;
					}
					double d = dps(trial);
					if (better(d, current, g, set[s.ordinal()]))
					{
						set = trial;
						current = d;
					}
				}
			}
		}
		return withVoid(set, true);
	}

	/**
	 * The set with your void for this style on (its helm, the elite top and robe when you have them, the gloves) and
	 * the other slots refilled around it (or, following a Wiki table, left as the table has them), when that does
	 * more; else the set. Void only works as a whole, so slot by slot it never looks better.
	 */
	GearItem[] withVoid(GearItem[] set, boolean refill)
	{
		GearItem[] v = voided(set, refill);
		return v != null && dps(v) > dps(set) + 1e-9 ? v : set;
	}

	/** The set with your whole void for this style on (refilling the other slots or not); null without one. */
	GearItem[] voided(GearItem[] set, boolean refill)
	{
		String helm = style == Style.MELEE ? "Void melee helm" : style == Style.RANGED ? "Void ranger helm"
			: "Void mage helm";
		GearItem h = owned(Slot.HEAD, helm), gloves = owned(Slot.HANDS, "Void knight gloves");
		GearItem top = owned(Slot.BODY, "Elite void top"), robe = owned(Slot.LEGS, "Elite void robe");
		top = top != null ? top : owned(Slot.BODY, "Void knight top");
		robe = robe != null ? robe : owned(Slot.LEGS, "Void knight robe");
		if (h == null || gloves == null || top == null || robe == null)
		{
			return null;
		}
		GearItem[] v = set.clone();
		v[Slot.HEAD.ordinal()] = h;
		v[Slot.HANDS.ordinal()] = gloves;
		v[Slot.BODY.ordinal()] = top;
		v[Slot.LEGS.ordinal()] = robe;
		java.util.Set<Slot> rest = java.util.EnumSet.allOf(Slot.class);
		rest.removeAll(java.util.EnumSet.of(Slot.HEAD, Slot.HANDS, Slot.BODY, Slot.LEGS));
		return refill ? improve(v, rest) : v;
	}

	/** The set with any void taken off and those slots filled again from your other gear. */
	GearItem[] withoutVoid(GearItem[] set)
	{
		GearItem[] out = set.clone();
		java.util.Set<Slot> again = java.util.EnumSet.noneOf(Slot.class);
		for (Slot s : Slot.values())
		{
			GearItem g = out[s.ordinal()];
			if (g != null && loose(g))
			{
				out[s.ordinal()] = null;
				again.add(s);
			}
		}
		return again.isEmpty() ? set : improve(out, again);
	}

	/** A void piece on its own: void only works as the whole set, which {@link #withVoid} puts on. */
	static boolean loose(GearItem g)
	{
		return g.hasTag("void-set");
	}

	/**
	 * The set without stray void pieces: when its void doesn't make the set bonus (a slayer helmet took the helm's
	 * place), those slots are filled again from your other gear.
	 */
	GearItem[] noPartialVoid(GearItem[] set)
	{
		if (Dps.voidSet(set, style)[0])
		{
			return set;
		}
		GearItem[] out = set.clone();
		java.util.Set<Slot> again = java.util.EnumSet.noneOf(Slot.class);
		for (Slot s : Slot.values())
		{
			GearItem g = out[s.ordinal()];
			if (g != null && loose(g))
			{
				out[s.ordinal()] = null;
				again.add(s);
			}
		}
		return again.isEmpty() ? set : improve(out, again);
	}

	/** A blessing: ammo-slot prayer with no ranged use. */
	static boolean blessing(GearItem g)
	{
		return g != null && slotOf(g) == Slot.AMMO && g.prayer > 0 && g.rstr == 0 && g.atk[GearItem.RANGED] <= 0;
	}

	/** An owned item in the slot whose name starts with this, or null. */
	private GearItem owned(Slot s, String prefix)
	{
		for (GearItem g : owned.getOrDefault(s, List.of()))
		{
			if (g.name.startsWith(prefix))
			{
				return g;
			}
		}
		return null;
	}

	/** One pass over these slots from a starting set: each takes the owned item that raises DPS most. */
	GearItem[] improve(GearItem[] start, java.util.Set<Slot> slots)
	{
		GearItem[] set = start.clone();
		double current = dps(set);
		for (Slot s : ORDER)
		{
			if (!slots.contains(s))
			{
				continue;
			}
			for (GearItem g : search.getOrDefault(s, List.of()))
			{
				GearItem[] trial = with(set, g);
				if (trial != null && (s != Slot.AMMO || Upgrades.fits(trial, g)))
				{
					double d = dps(trial);
					if (better(d, current, g, set[s.ordinal()]))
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
		for (GearItem g : search.getOrDefault(s, List.of()))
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
