package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Monster;
import com.gearadvisor.data.Slot;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Damage per second of a gear set against a monster, with the formulas of the OSRS Wiki DPS calculator
 * (weirdgloop/osrs-dps-calc): effective levels with truncated prayer factors, max hit trunc((eff*(bonus+64)+320)/640),
 * attack and defence rolls, and the calculator's hit chance. Expected damage per attack is accuracy × max hit ÷ 2.
 * <p>
 * Modelled: stances (best per monster), void sets (elite void adds 5% magic damage), ranged ammo compatibility, ranged
 * defence types, standard spells by magic level for autocasting staves, built-in spells of common powered staves
 * (Tumeken's shadow multiplies magic bonuses by 3), the Sanguinesti staff's +8 hits, Osmumten's fang (stab: hits
 * between 15% and 85% of the max, accuracy rolled twice). Not modelled: special attacks, slayer helm and salve (task or
 * undead only), demonbane, dragonbane and other target bonuses, set effects other than void, the twisted bow's
 * scaling, blowpipe darts, and powered staves not listed in {@link #builtIn}.
 */
final class Dps
{
	enum Style
	{
		MELEE("melee"), RANGED("ranged"), MAGIC("magic");

		final String key;

		Style(String key)
		{
			this.key = key;
		}
	}

	static final int ACCURATE = 0, AGGRESSIVE = 1, CONTROLLED = 2, RAPID = 3;
	static final int BEST = -1;   // stance: whichever gives the most DPS
	private static final int[][] DEFAULT_MELEE = {};
	/** Offensive stances per melee weapon category: {attack type, stance}. Defensive stances never win and are left out. */
	private static final Map<String, int[][]> MELEE_STANCES = new HashMap<>();

	static
	{
		int st = GearItem.STAB, sl = GearItem.SLASH, cr = GearItem.CRUSH;
		stances("Whip", sl, ACCURATE, sl, CONTROLLED);
		stances("Slash Sword", sl, ACCURATE, sl, AGGRESSIVE, st, CONTROLLED);
		stances("Claw", sl, ACCURATE, sl, AGGRESSIVE, st, CONTROLLED);
		stances("Stab Sword", st, ACCURATE, st, AGGRESSIVE, sl, AGGRESSIVE);
		stances("Blunt", cr, ACCURATE, cr, AGGRESSIVE);
		stances("Unarmed", cr, ACCURATE, cr, AGGRESSIVE);
		stances("Staff", cr, ACCURATE, cr, AGGRESSIVE);
		stances("Polestaff", cr, ACCURATE, cr, AGGRESSIVE);
		stances("Spear", st, CONTROLLED, sl, CONTROLLED, cr, CONTROLLED);
		stances("Axe", sl, ACCURATE, sl, AGGRESSIVE, cr, AGGRESSIVE);
		stances("2h Sword", sl, ACCURATE, sl, AGGRESSIVE, cr, AGGRESSIVE);
		stances("Scythe", sl, ACCURATE, sl, AGGRESSIVE, cr, AGGRESSIVE);
		stances("Pickaxe", st, ACCURATE, st, AGGRESSIVE, cr, AGGRESSIVE);
		stances("Partisan", st, ACCURATE, st, AGGRESSIVE, cr, AGGRESSIVE);
		stances("Polearm", st, CONTROLLED, sl, AGGRESSIVE);
		stances("Spiked", cr, ACCURATE, cr, AGGRESSIVE, st, CONTROLLED);
		stances("Bludgeon", cr, AGGRESSIVE);
		stances("Bulwark", cr, ACCURATE);
		stances("Banner", st, ACCURATE, sl, AGGRESSIVE, cr, CONTROLLED);
		stances("Bladed Staff", st, ACCURATE, sl, AGGRESSIVE);
	}

	private static void stances(String category, int... pairs)
	{
		int[][] s = new int[pairs.length / 2][];
		for (int i = 0; i < s.length; i++)
		{
			s[i] = new int[]{pairs[2 * i], pairs[2 * i + 1]};
		}
		MELEE_STANCES.put(category, s);
	}

	/** Standard spellbook: magic level → best spell max hit (Strike, Bolt, Blast, Wave, Surge of each element). */
	private static final int[][] SPELLS = {{1, 2}, {5, 4}, {9, 6}, {13, 8}, {17, 9}, {23, 10}, {29, 11}, {35, 12},
		{41, 13}, {47, 14}, {53, 15}, {59, 16}, {62, 17}, {65, 18}, {70, 19}, {75, 20}, {81, 21}, {85, 22}, {90, 23},
		{95, 24}};

	private Dps()
	{
	}

	/** One attack's numbers against one monster, for tests and tooltips. */
	static final class Hit
	{
		final int maxHit, speed;
		final long attackRoll, defenceRoll;
		final double accuracy, dps;

		Hit(int maxHit, int speed, long attackRoll, long defenceRoll, double accuracy, double bonusPerHit)
		{
			this.maxHit = maxHit;
			this.speed = speed;
			this.attackRoll = attackRoll;
			this.defenceRoll = defenceRoll;
			this.accuracy = accuracy;
			this.dps = speed <= 0 ? 0 : accuracy * (maxHit / 2.0 + bonusPerHit) / (speed * 0.6);
		}

		static final Hit NONE = new Hit(0, 0, 0, 0, 0, 0);
	}

	/** The gear set's summed bonuses for one style; ammo that the weapon can't fire is left out. */
	static final class Totals
	{
		final int[] atk = new int[5];
		int str, rstr, mdmgTenths;
		GearItem weapon;

		Totals(GearItem[] set, Style style)
		{
			weapon = set[Slot.WEAPON.ordinal()];
			for (GearItem g : set)
			{
				if (g == null || (g.slot == Slot.AMMO && style == Style.RANGED && !firesAmmo(weapon, g)))
				{
					continue;
				}
				for (int i = 0; i < 5; i++)
				{
					atk[i] += g.atk[i];
				}
				str += g.str;
				rstr += g.rstr;
				mdmgTenths += Math.round(g.mdmg * 10);
			}
		}
	}

	/** Mean DPS over the monsters, each with its best stance. */
	static double average(Style style, GearItem[] set, Combat c, List<Monster> monsters)
	{
		if (monsters.isEmpty())
		{
			return 0;
		}
		Totals t = new Totals(set, style);
		boolean[] voids = voidSet(set, style);
		double sum = 0;
		for (Monster m : monsters)
		{
			sum += best(style, t, voids, c, m).dps;
		}
		return sum / monsters.size();
	}

	static Hit vs(Style style, GearItem[] set, Combat c, Monster m)
	{
		return vs(style, set, c, m, BEST);
	}

	/** One stance only (ACCURATE, AGGRESSIVE, CONTROLLED for melee; ACCURATE or RAPID for ranged), as a test names it. */
	static Hit vs(Style style, GearItem[] set, Combat c, Monster m, int stance)
	{
		return best(style, new Totals(set, style), voidSet(set, style), c, m, stance);
	}

	private static Hit best(Style style, Totals t, boolean[] voids, Combat c, Monster m)
	{
		return best(style, t, voids, c, m, BEST);
	}

	private static Hit best(Style style, Totals t, boolean[] voids, Combat c, Monster m, int stance)
	{
		switch (style)
		{
			case MELEE:
				return melee(t, voids[0], c, m, stance);
			case RANGED:
				return ranged(t, voids[0], voids[1], c, m, stance);
			default:
				return magic(t, voids[0], voids[1], c, m);
		}
	}

	/** Strength level after prayer, before +8 and the stance: Burst of Strength adds 1 at level 20 or less. */
	static int meleeStrengthLevel(Combat c)
	{
		return c.burst ? (c.strength <= 20 ? c.strength + 1 : c.strength * 105 / 100) : c.strength * c.meleeStr / 100;
	}

	/** Ranged strength level after prayer, before +8 and the stance: Sharp Eye adds 1 at level 20 or less. */
	static int rangedStrengthLevel(Combat c)
	{
		return c.sharpEye ? (c.ranged <= 20 ? c.ranged + 1 : c.ranged * 105 / 100) : c.ranged * c.rangedStr / 100;
	}

	// ---- melee -----------------------------------------------------------------------------------------------------

	private static Hit melee(Totals t, boolean voidMelee, Combat c, Monster m, int stance)
	{
		GearItem w = t.weapon;
		int speed = w == null ? 4 : Math.max(1, w.speed);
		int[][] stances = MELEE_STANCES.getOrDefault(w == null ? "Unarmed" : w.style, DEFAULT_MELEE);
		if (stances.length == 0)
		{
			int type = bestType(t);
			stances = new int[][]{{type, ACCURATE}, {type, AGGRESSIVE}};
		}
		boolean fang = w != null && w.name.startsWith("Osmumten's fang");
		int only = c.weapon == Focus.Weapon.STAB ? GearItem.STAB : c.weapon == Focus.Weapon.SLASH ? GearItem.SLASH
			: c.weapon == Focus.Weapon.CRUSH ? GearItem.CRUSH : -1;
		Hit best = Hit.NONE;
		for (int[] s : stances)
		{
			if ((stance != BEST && s[1] != stance) || (only >= 0 && s[0] != only))
			{
				continue;
			}
			int a = c.attack * c.meleeAcc / 100 + 8 + (s[1] == ACCURATE ? 3 : s[1] == CONTROLLED ? 1 : 0);
			int st = meleeStrengthLevel(c) + 8 + (s[1] == AGGRESSIVE ? 3 : s[1] == CONTROLLED ? 1 : 0);
			if (voidMelee)
			{
				a = a * 11 / 10;
				st = st * 11 / 10;
			}
			long atkRoll = (long) a * (t.atk[s[0]] + 64);
			long defRoll = (long) (m.defenceLevel + 9) * (m.def[s[0]] + 64);
			int max = (st * (t.str + 64) + 320) / 640;
			Hit h;
			if (fang && s[0] == GearItem.STAB)
			{   // hits land between 15% and 85% of the max (uniform), and accuracy is rolled twice (outside ToA)
				int min = max * 3 / 20;
				h = new Hit(max - min, speed, atkRoll, defRoll, fangAccuracy(atkRoll, defRoll), min / 2.0);
			}
			else
			{
				h = new Hit(max, speed, atkRoll, defRoll, accuracy(atkRoll, defRoll), 0);
			}
			if (h.dps > best.dps)
			{
				best = h;
			}
		}
		return best;
	}

	/** Osmumten's fang's hit chance: the better of two accuracy rolls (BaseCalc.getFangAccuracyRoll). */
	static double fangAccuracy(long atk, long def)
	{
		if (atk < 0 || def < 0)
		{
			return accuracy(atk, def);
		}
		if (atk > def)
		{
			return 1 - (def + 2.0) * (2.0 * def + 3) / (6.0 * (atk + 1) * (atk + 1));
		}
		return atk * (4.0 * atk + 5) / (6.0 * (atk + 1) * (def + 1));
	}

	private static int bestType(Totals t)
	{
		int best = GearItem.STAB;
		for (int i = GearItem.SLASH; i <= GearItem.CRUSH; i++)
		{
			if (t.atk[i] > t.atk[best])
			{
				best = i;
			}
		}
		return best;
	}

	// ---- ranged ----------------------------------------------------------------------------------------------------

	private static Hit ranged(Totals t, boolean voidRanged, boolean elite, Combat c, Monster m, int stance)
	{
		GearItem w = t.weapon;
		if (w == null || !Roles.isRangedWeapon(w))
		{
			return Hit.NONE;
		}
		int defType = w.style.equals("Thrown") ? Monster.LIGHT : w.style.equals("Bow") ? Monster.STANDARD
			: Monster.HEAVY;
		if ((c.weapon == Focus.Weapon.THROWN && defType != Monster.LIGHT)
			|| (c.weapon == Focus.Weapon.BOWS && defType != Monster.STANDARD)
			|| (c.weapon == Focus.Weapon.CROSSBOWS && defType != Monster.HEAVY))
		{
			return Hit.NONE;
		}
		long defRoll = (long) (m.defenceLevel + 9) * (m.def[defType] + 64);
		Hit best = Hit.NONE;
		for (boolean accurate : new boolean[]{true, false})   // accurate, then rapid (one tick faster)
		{
			if (stance != BEST && accurate != (stance == ACCURATE))
			{
				continue;
			}
			int a = c.ranged * c.rangedAcc / 100 + 8 + (accurate ? 3 : 0);
			int st = rangedStrengthLevel(c) + 8 + (accurate ? 3 : 0);
			if (voidRanged)
			{
				a = a * 11 / 10;
				st = elite ? st * 9 / 8 : st * 11 / 10;
			}
			long atkRoll = (long) a * (t.atk[GearItem.RANGED] + 64);
			int max = (st * (t.rstr + 64) + 320) / 640;
			int speed = Math.max(1, w.speed - (accurate ? 0 : 1));
			Hit h = new Hit(max, speed, atkRoll, defRoll, accuracy(atkRoll, defRoll), 0);
			if (h.dps > best.dps)
			{
				best = h;
			}
		}
		return best;
	}

	/** Whether the weapon fires this ammunition: bows arrows, crossbows bolts, ballistae javelins; the rest none. */
	static boolean firesAmmo(GearItem weapon, GearItem ammo)
	{
		if (weapon == null)
		{
			return false;
		}
		String w = weapon.name.toLowerCase(), a = ammo.name.toLowerCase();
		if (weapon.style.equals("Bow"))
		{
			boolean noAmmo = w.startsWith("crystal bow") || w.startsWith("bow of faerdhinen") || w.startsWith("craw's bow")
				|| w.startsWith("webweaver bow") || w.startsWith("venator bow");
			return !noAmmo && a.contains("arrow") && arrowTier(a) <= bowTier(w);
		}
		if (weapon.style.equals("Crossbow"))
		{
			return w.contains("ballista") ? a.contains("javelin") : a.contains("bolt");
		}
		return false;
	}

	private static final String[] ARROW_TIERS = {"bronze", "iron", "steel", "mithril", "adamant", "rune", "amethyst",
		"dragon"};

	/** An arrow's metal tier (bronze 0 … dragon 7); arrows of no metal (training, ogre, broad, …) count as bronze. */
	static int arrowTier(String arrow)
	{
		for (int i = ARROW_TIERS.length - 1; i >= 0; i--)
		{
			if (arrow.contains(ARROW_TIERS[i]))
			{
				return i;
			}
		}
		return 0;
	}

	/** The best arrow tier a bow fires: normal 1 (iron), oak 2, willow 3, maple 4, yew 5, magic 6, others 7 (dragon). */
	static int bowTier(String bow)
	{
		if (bow.startsWith("shortbow") || bow.startsWith("longbow"))
		{
			return 1;
		}
		String[] woods = {"oak", "willow", "maple", "yew", "magic"};
		for (int i = 0; i < woods.length; i++)
		{
			if (bow.startsWith(woods[i] + " shortbow") || bow.startsWith(woods[i] + " longbow")
				|| bow.startsWith(woods[i] + " comp bow"))
			{
				return i + 2;
			}
		}
		return ARROW_TIERS.length - 1;
	}

	// ---- magic -----------------------------------------------------------------------------------------------------

	private static Hit magic(Totals t, boolean voidMagic, boolean elite, Combat c, Monster m)
	{
		GearItem w = t.weapon;
		if (w == null)
		{
			return Hit.NONE;
		}
		int base;
		int speed;
		boolean powered = w.style.equals("Powered Staff") || w.style.equals("Powered Book");
		if ((c.weapon == Focus.Weapon.POWERED && !powered) || (c.weapon == Focus.Weapon.SPELLS && powered))
		{
			return Hit.NONE;
		}
		int matk = t.atk[GearItem.MAGIC];
		int dmg = t.mdmgTenths;
		if (powered)
		{
			base = builtIn(w.name, c.magic);
			if (base <= 0)
			{
				return Hit.NONE;
			}
			speed = Math.max(1, w.speed);
			if (w.name.equals("Tumeken's shadow"))
			{
				matk *= 3;
				dmg = Math.min(1000, dmg * 3);
			}
		}
		else if (w.style.equals("Staff") || w.style.equals("Bladed Staff"))
		{
			base = 0;
			for (int[] s : SPELLS)
			{
				if (c.magic >= s[0])
				{
					base = s[1];
				}
			}
			speed = 5;
		}
		else
		{
			return Hit.NONE;   // no autocasting weapon
		}
		int a = c.magic * c.magicAcc / 100 + 9 + (powered ? 2 : 0);   // powered staves fight on accurate (+2)
		if (voidMagic)
		{
			a = a * 29 / 20;
			if (elite)
			{
				dmg += 50;   // elite void: +5% magic damage, after Tumeken's shadow triples the rest
			}
		}
		long atkRoll = (long) a * (matk + 64);
		long defRoll = (long) (m.magicLevel + 9) * (m.def[Monster.MAGIC] + 64);
		int max = base + base * (dmg + c.magicDmg) / 1000;
		boolean sang = w.name.toLowerCase().contains("sanguinesti staff");
		return new Hit(max, speed, atkRoll, defRoll, accuracy(atkRoll, defRoll), sang ? 0.2 * 8 : 0);
	}

	/** The built-in spell's max hit of a powered staff at this magic level, or 0 for one this model doesn't know. */
	static int builtIn(String name, int magic)
	{
		String n = name.toLowerCase();
		int third = magic / 3;
		if (n.startsWith("trident of the seas"))
		{
			return Math.max(1, third - 5);
		}
		if (n.startsWith("trident of the swamp"))
		{
			return Math.max(1, third - 2);
		}
		if (n.startsWith("sanguinesti staff") || n.startsWith("holy sanguinesti staff"))
		{
			return Math.max(1, third);
		}
		if (n.startsWith("tumeken's shadow"))
		{
			return Math.max(1, third + 1);
		}
		if (n.startsWith("thammaron's sceptre"))
		{
			return Math.max(1, third - 8);
		}
		if (n.startsWith("accursed sceptre"))
		{
			return Math.max(1, third - 6);
		}
		if (n.startsWith("eye of ayak"))
		{
			return Math.max(1, third - 6);
		}
		if (n.startsWith("warped sceptre"))
		{
			return Math.max(1, (8 * magic + 96) / 37);
		}
		if (n.startsWith("bone staff"))
		{
			return Math.max(1, third - 5) + 10;
		}
		if (n.startsWith("starter staff"))
		{
			return 8;
		}
		if (n.startsWith("crystal staff") || n.startsWith("corrupted staff"))
		{
			return n.contains("perfected") ? 39 : n.contains("attuned") ? 31 : n.contains("basic") ? 23 : 0;
		}
		return 0;
	}

	// ---- shared ----------------------------------------------------------------------------------------------------

	/** The hit chance of the OSRS Wiki DPS calculator (BaseCalc.getNormalAccuracyRoll), negative rolls included. */
	static double accuracy(long atk, long def)
	{
		if (atk < 0)
		{
			atk = Math.min(0, atk + 2);
		}
		if (def < 0)
		{
			def = Math.min(0, def + 2);
		}
		if (atk >= 0 && def >= 0)
		{
			return std(atk, def);
		}
		if (atk >= 0)
		{
			return 1 - 1.0 / (-def + 1) / (atk + 1);
		}
		if (def >= 0)
		{
			return 0;
		}
		return std(-def, -atk);
	}

	private static double std(long a, long d)
	{
		return a > d ? 1 - (d + 2.0) / (2.0 * (a + 1)) : a / (2.0 * (d + 1));
	}

	/** {full void set whose helm matches the style, elite top and robe}: a ranger helm boosts ranged only. */
	private static boolean[] voidSet(GearItem[] set, Style style)
	{
		GearItem head = set[Slot.HEAD.ordinal()], body = set[Slot.BODY.ordinal()], legs = set[Slot.LEGS.ordinal()];
		GearItem hands = set[Slot.HANDS.ordinal()];
		if (head == null || body == null || legs == null || hands == null || !hands.name.startsWith("Void knight gloves"))
		{
			return new boolean[]{false, false};
		}
		boolean eliteTop = body.name.startsWith("Elite void top"), eliteLegs = legs.name.startsWith("Elite void robe");
		boolean top = eliteTop || body.name.startsWith("Void knight top");
		boolean robe = eliteLegs || legs.name.startsWith("Void knight robe");
		String helmName = style == Style.MELEE ? "Void melee helm" : style == Style.RANGED ? "Void ranger helm"
			: "Void mage helm";
		return new boolean[]{top && robe && head.name.startsWith(helmName), eliteTop && eliteLegs};
	}
}
