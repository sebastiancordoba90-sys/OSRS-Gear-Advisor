package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Slot;
import com.gearadvisor.engine.Purpose.Role;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which purposes an item has, and whether one item is at least as good as another for a purpose. Every rule that
 * decides "the same job" or "better at it" lives here, so tests can pin it down in one place.
 */
final class Roles
{
	/** A melee weapon covers an attack style when its bonus there is at least this share of its best melee bonus. */
	static final double ATTACK_STYLE_SHARE = 0.8;
	/** Armour with at least this much total defence also has the tank purpose. */
	static final int TANK_DEFENCE = 30;

	private static final Set<String> MAGIC_WEAPONS = Set.of("Staff", "Powered Staff", "Bladed Staff", "Powered Book");
	private static final Set<String> RANGED_WEAPONS = Set.of("Bow", "Crossbow", "Thrown", "Chinchompas", "Salamander",
		"Gun");
	private static final Pattern ELEMENT = Pattern.compile("\\b(air|water|earth|fire|smoke|steam|lava|mud|dust|mist)\\b",
		Pattern.CASE_INSENSITIVE);
	/** Combination staves save two elements' runes. */
	private static final Map<String, String> COMBINED = Map.of("smoke", "air fire", "steam", "water fire",
		"lava", "earth fire", "mud", "water earth", "dust", "air earth", "mist", "air water");

	private Roles()
	{
	}

	static double meleeScore(GearItem i)
	{
		return Math.max(i.atk[GearItem.STAB], Math.max(i.atk[GearItem.SLASH], i.atk[GearItem.CRUSH])) + i.str;
	}

	static boolean isRangedWeapon(GearItem i)
	{
		return (i.slot == Slot.WEAPON || i.slot == Slot.TWO_HANDED) && RANGED_WEAPONS.contains(i.style);
	}

	static double rangedScore(GearItem i)
	{
		return i.atk[GearItem.RANGED] + i.rstr;
	}

	static double magicScore(GearItem i)
	{
		return i.atk[GearItem.MAGIC] + i.mdmg * 3;
	}

	/** The same score the pipeline uses to place items on the "melee/…", "ranged/…" and "magic/…" ladders. */
	static double styleScore(GearItem i, String style)
	{
		switch (style)
		{
			case "melee":
				return meleeScore(i);
			case "ranged":
				return rangedScore(i);
			default:
				return magicScore(i);
		}
	}

	static int defenceTotal(GearItem i)
	{
		int s = 0;
		for (short d : i.def)
		{
			s += d;
		}
		return s;
	}

	/** Every purpose of an item, combat styles first (best style first). Cosmetics with no stats have none. */
	static List<Purpose> of(GearItem i)
	{
		if (i.slot == Slot.OTHER)
		{
			return Collections.emptyList();
		}
		String slot = Purpose.ladderSlot(i);
		boolean weapon = slot.equals("weapon");
		List<Purpose> out = new ArrayList<>(4);
		String primary = null;
		boolean tool = false;
		for (String t : i.tags)
		{
			tool |= t.startsWith("tool:");
		}

		if (tool)
		{
			// a pickaxe's job is mining: its melee stats don't make it compete with weapons
		}
		else if (weapon && MAGIC_WEAPONS.contains(i.style) && !i.name.contains("flail"))   // the Wiki files flails as staves
		{
			out.add(new Purpose(Role.MAGIC, slot, -1, null));
			primary = "magic";
		}
		else if (weapon && RANGED_WEAPONS.contains(i.style))
		{
			out.add(new Purpose(Role.RANGED, slot, -1, null));
			primary = "ranged";
		}
		else
		{
			// a weapon does its best style's job; armour does every style it adds offence to, best first: barrows
			// gloves and avernic treads are melee, ranged and magic gear alike, and each style's DPS decides
			double m = meleeScore(i), r = rangedScore(i), g = magicScore(i);
			double best = Math.max(m, Math.max(r, g));
			double[] scores = {m, r, g};
			String[] names = {"melee", "ranged", "magic"};
			Integer[] order = {0, 1, 2};
			java.util.Arrays.sort(order, (x, y) -> Double.compare(scores[y], scores[x]));
			for (int k : order)
			{
				if (best <= 0 || scores[k] <= 0 || (weapon && scores[k] < best))
				{
					continue;
				}
				if (k == 0)
				{
					addMelee(out, i, slot, weapon);
				}
				else
				{
					out.add(new Purpose(k == 1 ? Role.RANGED : Role.MAGIC, slot, -1, null));
				}
				primary = primary == null ? names[k] : primary;
			}
		}
		boolean blessing = i.slot == Slot.AMMO && i.prayer > 0 && i.rstr == 0 && i.atk[GearItem.RANGED] <= 0;
		if (!weapon && (i.hasTag("slayer-task") || i.hasTag("undead") || i.hasTag("void-set") || blessing
			|| Dps.HEAT_BOOTS.contains(i.name)))
		{   // its bonus is an effect, not stats: a slayer helmet on task, a salve amulet or void can be any style's best
			for (Role r : new Role[]{Role.MELEE, Role.RANGED, Role.MAGIC})
			{
				if (out.stream().noneMatch(p -> p.role == r))
				{
					out.add(new Purpose(r, slot, -1, null));
				}
			}
		}
		if (!weapon && i.prayer > 0)
		{
			out.add(new Purpose(Role.PRAYER, slot, -1, null));
		}
		if (!weapon && defenceTotal(i) >= TANK_DEFENCE)
		{
			out.add(new Purpose(Role.TANK, slot, -1, null));
		}
		for (String t : i.tags)
		{
			if (t.equals("special") && weapon)
			{
				out.add(new Purpose(Role.SPECIAL, slot, -1, primary == null ? "melee" : primary));
			}
			else if (t.startsWith("tool:"))
			{
				out.add(new Purpose(Role.TOOL, slot, -1, t.substring(5)));
			}
			else if (t.startsWith("outfit:"))
			{
				out.add(new Purpose(Role.OUTFIT, slot, -1, t.substring(7)));
			}
		}
		return out;
	}

	private static void addMelee(List<Purpose> out, GearItem i, String slot, boolean weapon)
	{
		if (!weapon)
		{
			out.add(new Purpose(Role.MELEE, slot, -1, null));
			return;
		}
		int best = Math.max(i.atk[GearItem.STAB], Math.max(i.atk[GearItem.SLASH], i.atk[GearItem.CRUSH]));
		if (best <= 0)
		{
			out.add(new Purpose(Role.MELEE, slot, -1, null));   // strength-only weapon: any style
			return;
		}
		for (int s = GearItem.STAB; s <= GearItem.CRUSH; s++)
		{
			if (i.atk[s] > 0 && i.atk[s] >= ATTACK_STYLE_SHARE * best)
			{
				out.add(new Purpose(Role.MELEE, slot, s, null));
			}
		}
	}

	/**
	 * Compares b with a for one purpose of a. Returns -1 when b is worse somewhere that matters (or can't do the job), 0
	 * when b is at least as good everywhere, 1 when it is also strictly better somewhere. Tools are compared by ladder
	 * position, which the caller passes (-1 when not on the ladder).
	 */
	static int compare(Purpose p, GearItem a, GearItem b, int toolRankA, int toolRankB)
	{
		boolean weapon = p.slot.equals("weapon");
		boolean combat = p.role == Role.MELEE || p.role == Role.RANGED || p.role == Role.MAGIC;
		if (weapon && combat)
		{
			if (a.slot == Slot.WEAPON && b.slot == Slot.TWO_HANDED)
			{
				return -1;   // a two-handed weapon costs the shield slot, so it never replaces a one-handed one
			}
			if (a.speed > 0 && b.speed > a.speed)
			{
				return -1;   // slower: more damage per hit isn't enough to call it better without a DPS model
			}
		}
		switch (p.role)
		{
			case MELEE:
				if (weapon)
				{
					int s = p.attackStyle;
					return s < 0 ? ge(b.str - a.str) : all(b.atk[s] - a.atk[s], b.str - a.str);
				}
				return all(b.atk[0] - a.atk[0], b.atk[1] - a.atk[1], b.atk[2] - a.atk[2], b.str - a.str);
			case RANGED:
				if (weapon && !a.style.equals(b.style))
				{
					return -1;   // bows, crossbows and thrown weapons take different ammunition
				}
				return all(b.atk[GearItem.RANGED] - a.atk[GearItem.RANGED], b.rstr - a.rstr);
			case MAGIC:
				if (weapon && (!a.style.equals(b.style) || !elements(b).containsAll(elements(a))))
				{
					return -1;   // a staff of fire saves fire runes; only another fire staff replaces it
				}
				return all(b.atk[GearItem.MAGIC] - a.atk[GearItem.MAGIC], Float.compare(b.mdmg, a.mdmg));
			case PRAYER:
				return ge(b.prayer - a.prayer);
			case TANK:
				return ge(defenceTotal(b) - defenceTotal(a));
			case TOOL:
				return toolRankA < 0 || toolRankB < 0 ? -1 : ge(toolRankB - toolRankA);
			default:
				return -1;       // special attacks and outfit pieces each do a job no other item does
		}
	}

	private static int ge(int diff)
	{
		return diff < 0 ? -1 : diff > 0 ? 1 : 0;
	}

	private static int all(int... diffs)
	{
		int r = 0;
		for (int d : diffs)
		{
			if (d < 0)
			{
				return -1;
			}
			if (d > 0)
			{
				r = 1;
			}
		}
		return r;
	}

	static Set<String> elements(GearItem i)
	{
		Set<String> out = new HashSet<>(2);
		Matcher m = ELEMENT.matcher(i.name);
		while (m.find())
		{
			String e = m.group(1).toLowerCase();
			Collections.addAll(out, COMBINED.getOrDefault(e, e).split(" "));
		}
		return out;
	}
}
