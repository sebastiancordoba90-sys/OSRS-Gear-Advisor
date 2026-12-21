package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Monster;
import com.gearadvisor.data.Slot;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Damage per second of a gear set against a monster, with the formulas of the OSRS Wiki DPS calculator
 * (weirdgloop/osrs-dps-calc): effective levels with truncated prayer factors, max hit trunc((eff*(bonus+64)+320)/640),
 * attack and defence rolls, and the calculator's hit chance. Expected damage per attack is accuracy × max hit ÷ 2.
 * <p>
 * Modelled: stances (best per monster), void sets (elite void adds 5% magic damage), ranged ammo compatibility, ranged
 * defence types, standard spells by magic level for autocasting staves, built-in spells of common powered staves
 * (Tumeken's shadow multiplies magic bonuses by 3), the Sanguinesti staff's +8 hits, Osmumten's fang (stab: hits
 * between 15% and 85% of the max, accuracy rolled twice), and target bonuses ({@link #bonus}): the salve amulets
 * against undead, else the black mask or slayer helmet on a slayer task; then demonbane (Arclight, Emberlight,
 * Silverlight, Darklight), dragonbane (dragon hunter lance and crossbow) and the keris against kalphites. Not
 * modelled: special attacks, set effects other than void, blowpipe darts, and powered
 * staves not listed in {@link #builtIn}.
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
	/** The element of SPELLS[i] is ELEMENTS[i % 4]: each tier goes wind, water, earth, fire. */
	private static final String[] ELEMENTS = {"air", "water", "earth", "fire"};
	/** Ancient Magicks: magic level → best spell max hit (Rush, Burst, Blitz, Barrage). */
	private static final int[][] ANCIENT = {{50, 13}, {52, 14}, {56, 15}, {58, 16}, {62, 17}, {64, 18}, {68, 21},
		{70, 22}, {74, 23}, {76, 24}, {80, 25}, {82, 26}, {86, 27}, {88, 28}, {92, 29}, {94, 30}};
	/** Arceuus: Ghostly, Skeletal, Undead Grasp (any target); Inferior, Superior, Dark Demonbane (demons only). */
	private static final int[][] GRASP = {{35, 12}, {56, 17}, {79, 24}};
	private static final int[][] DEMONBANE = {{44, 16}, {62, 23}, {82, 30}};
	/** Staves that autocast Ancient Magicks, and Arceuus spells, as the Wiki's Autocast page lists them. */
	private static final String[] ANCIENT_STAVES = {"ancient staff", "ancient sceptre", "smoke ancient sceptre",
		"shadow ancient sceptre", "blood ancient sceptre", "ice ancient sceptre", "thammaron's sceptre (a)",
		"accursed sceptre (a)", "ahrim's staff", "blue moon spear", "master wand", "dragon hunter wand", "kodai wand",
		"nightmare staff", "eldritch nightmare staff", "volatile nightmare staff"};
	private static final String[] ARCEUUS_STAVES = {"skull sceptre", "slayer's staff", "ahrim's staff",
		"blue moon spear", "staff of the dead", "toxic staff of the dead", "purging staff", "master wand", "kodai wand"};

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
		GearItem weapon, head, neck, ammo, ring;
		boolean heatBoots;   // boots of stone, brimstone or granite: the Karuulm dungeon's floor   // ammo: only what the weapon fires
		private String[] lower;   // weapon, head, neck, ammo, ring names in lower case: made when a target bonus needs them

		String[] lower()
		{
			if (lower == null)
			{
				lower = new String[]{low(weapon), low(head), low(neck), low(ammo), low(ring)};
			}
			return lower;
		}

		private static String low(GearItem g)
		{
			return g == null ? "" : g.name.toLowerCase();
		}

		Totals(GearItem[] set, Style style)
		{
			weapon = set[Slot.WEAPON.ordinal()];
			head = set[Slot.HEAD.ordinal()];
			neck = set[Slot.NECK.ordinal()];
			ring = set[Slot.RING.ordinal()];
			GearItem feet = set[Slot.FEET.ordinal()];
			heatBoots = feet != null && HEAT_BOOTS.contains(feet.name);
			for (GearItem g : set)
			{
				if (g == null || (g.slot == Slot.AMMO && style == Style.RANGED && !firesAmmo(weapon, g)))
				{
					continue;
				}
				if (g.slot == Slot.AMMO)
				{
					ammo = g;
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
		if (m.hotFloor && !c.bareFloor && !t.heatBoots)
		{
			return Hit.NONE;   // without heat-proof boots you can't stay in the Karuulm dungeon to fight
		}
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
		if (!m.hitBy(Monster.HIT_MELEE) && (w == null || !"Polearm".equals(w.style)))
		{
			return Hit.NONE;   // out of melee reach: only a halberd gets there
		}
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
			double[] b = bonus(Style.MELEE, t, c, m);
			atkRoll = (long) (atkRoll * b[0]);
			max = (int) (max * b[1]);
			if (m.corp && !(s[0] == GearItem.STAB && corpbane(w)))
			{
				max /= 2;   // the Corporeal Beast halves it
			}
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
			: Monster.HEAVY;   // crossbows, ballistae and chinchompas: heavy
		boolean chins = w.style.equals("Chinchompas");
		// chinchompas are thrown, though they hit against heavy ranged defence
		if ((c.weapon == Focus.Weapon.THROWN && defType != Monster.LIGHT && !chins)
			|| (c.weapon == Focus.Weapon.BOWS && defType != Monster.STANDARD)
			|| (c.weapon == Focus.Weapon.CROSSBOWS && (defType != Monster.HEAVY || chins)))
		{
			return Hit.NONE;
		}
		long defRoll = (long) (m.defenceLevel + 9) * (m.def[defType] + 64);
		int[] tbow = w.name.startsWith("Twisted bow") ? twistedBow(m) : null;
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
			double[] b = bonus(Style.RANGED, t, c, m);
			atkRoll = (long) (atkRoll * b[0]);
			max = (int) (max * b[1]);
			if (tbow != null)
			{
				atkRoll = atkRoll * tbow[0] / 100;
				max = max * tbow[1] / 100;
			}
			if (m.corp)
			{
				max /= 2;   // the Corporeal Beast halves every ranged hit
			}
			int speed = Math.max(1, w.speed - (accurate ? 0 : 1));
			Hit h = new Hit(max, speed, atkRoll, defRoll, accuracy(atkRoll, defRoll), 0);
			if (h.dps > best.dps)
			{
				best = h;
			}
		}
		return best;
	}

	/** Whether the weapon needs ammunition: bows (but the crystal family) and crossbows. */
	static boolean needsAmmo(GearItem weapon)
	{
		if (weapon == null || !(weapon.style.equals("Bow") || weapon.style.equals("Crossbow")))
		{
			return false;
		}
		String w = weapon.name.toLowerCase();
		return !(w.startsWith("crystal bow") || w.startsWith("bow of faerdhinen") || w.startsWith("craw's bow")
			|| w.startsWith("webweaver bow") || w.startsWith("venator bow"));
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
			if (w.contains("ballista"))
			{
				return a.contains("javelin");
			}
			if (w.startsWith("karil's crossbow"))
			{
				return a.startsWith("bolt rack");
			}
			if (w.startsWith("hunters' sunlight crossbow"))
			{
				return a.contains("antler bolts");
			}
			if (w.startsWith("hunters' crossbow"))
			{
				return a.contains("kebbit bolts");
			}
			if (a.contains("ascension") || w.contains("ascension"))
			{
				return a.contains("ascension") && w.contains("ascension");
			}
			if (w.startsWith("dorgeshuun crossbow"))
			{
				return a.startsWith("bone bolts");
			}
			if (!a.contains("bolt") || a.startsWith("bolt rack") || a.contains("antler bolts") || a.contains("kebbit bolts")
				|| a.startsWith("bone bolts"))
			{
				return false;   // those only fit their own crossbows
			}
			return boltTier(a) <= crossbowTier(w);
		}
		return false;
	}

	private static final String[] BOLT_METALS = {"bronze", "blurite", "iron", "steel", "mithril", "adamant", "rune",
		"dragon"};
	/** Gem-tipped bolts by the metal they're made on: opal bronze … onyx and dragonstone rune. */
	private static final String[][] BOLT_GEMS = {{"opal", "bronze"}, {"jade", "blurite"}, {"pearl", "iron"},
		{"topaz", "steel"}, {"sapphire", "mithril"}, {"emerald", "mithril"}, {"ruby", "adamant"}, {"diamond", "adamant"},
		{"dragonstone", "rune"}, {"onyx", "rune"}, {"amethyst", "rune"}};

	/** A bolt's metal tier (bronze 0 … dragon 7): its metal, else its gem's; broad and unknown bolts count as rune. */
	static int boltTier(String bolt)
	{
		if (bolt.contains("dragon bolts") || bolt.contains("dragon bolt"))
		{
			return 7;
		}
		for (int i = BOLT_METALS.length - 1; i >= 0; i--)
		{
			if (bolt.startsWith(BOLT_METALS[i]) || bolt.startsWith(BOLT_METALS[i].equals("rune") ? "runite" : "-"))
			{
				return i;
			}
		}
		for (String[] g : BOLT_GEMS)
		{
			if (bolt.startsWith(g[0]))
			{
				return java.util.Arrays.asList(BOLT_METALS).indexOf(g[1]);
			}
		}
		return 6;
	}

	/** The best bolt tier a crossbow fires: its metal; dragon, armadyl, zaryte and dragon hunter crossbows all. */
	static int crossbowTier(String crossbow)
	{
		for (String top : new String[]{"dragon", "armadyl", "zaryte"})
		{
			if (crossbow.startsWith(top))
			{
				return 7;
			}
		}
		for (int i = BOLT_METALS.length - 2; i >= 0; i--)
		{
			if (crossbow.startsWith(BOLT_METALS[i]) || (i == 6 && crossbow.startsWith("runite")))
			{
				return i;
			}
		}
		return 0;   // the plain crossbow and phoenix crossbow fire bronze bolts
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
		boolean powered = w.style.equals("Powered Staff") || w.style.equals("Powered Book");
		boolean staff = w.style.equals("Staff") || w.style.equals("Bladed Staff");
		Focus.Weapon only = c.weapon.view == Focus.View.MAGIC ? c.weapon : Focus.Weapon.ANY;
		String n = w.name.toLowerCase();
		double[] b = bonus(Style.MAGIC, t, c, m);   // the same for every spell: worked out once
		boolean sang = n.contains("sanguinesti staff");
		if (powered)
		{
			if (only != Focus.Weapon.ANY && only != Focus.Weapon.POWERED)
			{
				return Hit.NONE;
			}
			int base = builtIn(w.name, c.magic);
			return base <= 0 ? Hit.NONE : cast(t, voidMagic, elite, c, m, b, sang, base, Math.max(1, w.speed), true, 1, 0);
		}
		if (!staff || only == Focus.Weapon.POWERED)
		{
			return Hit.NONE;   // no autocasting weapon, or not the one asked for
		}
		Hit best = Hit.NONE;
		if (only == Focus.Weapon.ANY || only == Focus.Weapon.STANDARD)
		{
			best = better(best, cast(t, voidMagic, elite, c, m, b, sang, top(SPELLS, c.magic), 5, false, 1, 0));
			int element = Arrays.asList(ELEMENTS).indexOf(m.weakness());
			if (element >= 0)
			{   // the best spell of the element it's weak to: that much more accuracy and max hit
				int base = 0;
				for (int i = element; i < SPELLS.length; i += ELEMENTS.length)
				{
					if (c.magic >= SPELLS[i][0])
					{
						base = SPELLS[i][1];
					}
				}
				int pct = m.weaknessPercent();
				best = better(best, cast(t, voidMagic, elite, c, m, b, sang, base, 5, false, 1 + pct / 100.0, base * pct / 100));
			}
		}
		if ((only == Focus.Weapon.ANY || only == Focus.Weapon.ANCIENT) && c.ancients && named(n, ANCIENT_STAVES))
		{
			best = better(best, cast(t, voidMagic, elite, c, m, b, sang, top(ANCIENT, c.magic), 5, false, 1, 0));
		}
		if ((only == Focus.Weapon.ANY || only == Focus.Weapon.ARCEUUS) && named(n, ARCEUUS_STAVES))
		{
			best = better(best, cast(t, voidMagic, elite, c, m, b, sang, top(GRASP, c.magic), 5, false, 1, 0));
			if (m.is("demon"))
			{   // demonbane: +20% accuracy, doubled by the purging staff
				best = better(best, cast(t, voidMagic, elite, c, m, b, sang, top(DEMONBANE, c.magic), 5, false,
					n.startsWith("purging staff") ? 1.4 : 1.2, 0));
			}
		}
		return best;
	}

	/** The best max hit a spell table gives at this magic level; 0 below its first spell. */
	private static int top(int[][] table, int magic)
	{
		int base = 0;
		for (int[] s : table)
		{
			if (magic >= s[0])
			{
				base = s[1];
			}
		}
		return base;
	}

	private static boolean named(String lowerName, String[] prefixes)
	{
		for (String p : prefixes)
		{
			if (lowerName.startsWith(p))
			{
				return true;
			}
		}
		return false;
	}

	private static Hit better(Hit a, Hit b)
	{
		return b.dps > a.dps ? b : a;
	}

	/** One spell: base max hit, its speed, and a spell's own accuracy factor and flat extra max hit. */
	private static Hit cast(Totals t, boolean voidMagic, boolean elite, Combat c, Monster m, double[] b, boolean sang,
		int base, int speed, boolean powered, double spellAcc, int extra)
	{
		if (base <= 0)
		{
			return Hit.NONE;
		}
		GearItem w = t.weapon;
		int matk = t.atk[GearItem.MAGIC];
		int dmg = t.mdmgTenths;
		if (powered && w.name.equals("Tumeken's shadow"))
		{
			matk *= 3;
			dmg = Math.min(1000, dmg * 3);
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
		long atkRoll = (long) ((long) a * (matk + 64) * spellAcc);
		long defRoll = (long) (m.magicLevel + 9) * (m.def[Monster.MAGIC] + 64);
		int max = base + extra + (base + extra) * (dmg + c.magicDmg) / 1000;
		atkRoll = (long) (atkRoll * b[0]);
		max = (int) (max * b[1]);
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

	// ---- target bonuses --------------------------------------------------------------------------------------------

	private static final double[] NO_BONUS = {1, 1};
	/** Boots that keep the Karuulm Slayer Dungeon's floor from burning you. */
	static final java.util.Set<String> HEAT_BOOTS = java.util.Set.of("Boots of stone", "Boots of Brimstone",
		"Granite boots");
	private static final double[] CANT_HURT = {0, 0};

	/** {accuracy, damage} of a vampyrebane weapon against vampyres, or null for any other weapon. */
	private static double[] vampyrebane(Style style, String w)
	{
		if (style == Style.RANGED)
		{
			return w.startsWith("blisterwood stake") ? new double[]{1.25, 1.25} : null;
		}
		if (style != Style.MELEE)
		{
			return null;
		}
		if (w.startsWith("sunspear"))
		{
			return new double[]{1.25, 1.5};
		}
		if (w.startsWith("hallowed flail"))
		{
			return new double[]{1.25, 1.25};
		}
		if (w.startsWith("blisterwood flail"))
		{
			return new double[]{1.05, 1.25};
		}
		if (w.startsWith("blisterwood sickle"))
		{
			return new double[]{1.05, 1.15};
		}
		return w.startsWith("ivandis flail") ? new double[]{1, 1.2} : null;
	}

	/**
	 * {attack roll factor, max hit factor} against this monster. A salve amulet against undead (melee 7/6, the (e) 6/5;
	 * the (i) also ranged 7/6 and magic 1.15, the (ei) 6/5 and 1.2) wins over a black mask or slayer helmet on task
	 * (melee 7/6; the imbued ones also ranged and magic 1.15); they never stack. Then the weapon's own bonus.
	 */
	static double[] bonus(Style style, Totals t, Combat c, Monster m)
	{
		if (!c.onTask && !m.typed())
		{
			return NO_BONUS;   // the usual case, and a hot path
		}
		boolean undead = m.is("undead"), demon = m.is("demon"), dragon = m.is("dragon"), kalphite = m.is("kalphite");
		boolean vamp3 = m.is("vampyre3"), vampyre = vamp3 || m.is("vampyre1") || m.is("vampyre2"), leafy = m.is("leafy");
		boolean golem = m.is("golem");
		if (!undead && !demon && !dragon && !kalphite && !vampyre && !leafy && !golem && !c.onTask)
		{
			return NO_BONUS;   // the usual case, and a hot path: no names to look at
		}
		double acc = 1, dmg = 1;
		String[] low = t.lower();
		String neck = low[2], head = low[1];
		boolean salve = undead && neck.startsWith("salve amulet");
		if (salve)
		{
			boolean imbued = neck.contains("(i)") || neck.contains("(ei)");
			boolean enchanted = neck.contains("(e)") || neck.contains("(ei)");
			double f = style == Style.MELEE ? (enchanted ? 1.2 : 7 / 6.0)
				: !imbued ? 1 : style == Style.RANGED ? (enchanted ? 1.2 : 7 / 6.0) : (enchanted ? 1.2 : 1.15);
			acc *= f;
			dmg *= f;
		}
		else if (c.onTask && (head.contains("slayer helmet") || head.startsWith("black mask")))
		{
			boolean imbued = head.contains("(i)");
			double f = style == Style.MELEE ? 7 / 6.0 : imbued ? 1.15 : 1;
			acc *= f;
			dmg *= f;
		}
		String w = low[0];
		if (demon)
		{
			if (style == Style.MELEE && (w.startsWith("arclight") && !w.contains("inactive") || w.startsWith("emberlight")))
			{
				acc *= 1.7;
				dmg *= 1.7;
			}
			else if (style == Style.MELEE && (w.startsWith("silverlight") || w.startsWith("darklight")))
			{
				dmg *= 1.6;
			}
			else if (style == Style.RANGED && w.startsWith("scorching bow"))
			{   // its 30% damage adds to an imbued slayer helmet's 15% (45%, not 49.5%)
				acc *= 1.3;
				dmg = dmg > 1 ? dmg + 0.3 : dmg * 1.3;
			}
		}
		if (dragon)
		{
			if (style == Style.MELEE && w.startsWith("dragon hunter lance"))
			{
				acc *= 1.2;
				dmg *= 1.2;
			}
			else if (style == Style.RANGED && w.startsWith("dragon hunter crossbow"))
			{
				acc *= 1.3;
				dmg *= 1.25;
			}
			else if (style == Style.MAGIC && w.startsWith("dragon hunter wand"))
			{
				acc *= 1.75;
				dmg *= 1.4;
			}
		}
		if (style == Style.MELEE && kalphite && w.startsWith("keris"))
		{
			dmg *= 4 / 3.0;
		}
		if (vampyre)
		{
			double[] bane = vampyrebane(style, w);
			boolean silver = bane != null || w.startsWith("silver sickle") || w.startsWith("silverlight")
				|| w.startsWith("darklight") || w.startsWith("rod of ivandis") || low[3].startsWith("silver bolts");
			if (vamp3 && bane == null || m.is("vampyre2") && !silver)
			{
				return CANT_HURT;   // tier 3: only vampyrebane weapons; tier 2: silver (Efaritay's aid aside)
			}
			if (bane != null)
			{
				acc *= bane[0];
				dmg *= bane[1];
			}
			else if (silver)
			{
				dmg *= 1.1;
			}
			if (low[4].startsWith("efaritay's aid"))
			{
				acc *= silver ? 1.15 : 1;
				dmg *= 1.1;
			}
		}
		if (leafy)
		{
			boolean hurts = style == Style.MELEE ? w.startsWith("leaf-bladed")
				: style == Style.RANGED ? low[3].contains("broad")
				: w.startsWith("slayer's staff");   // Magic Dart
			if (!hurts)
			{
				return CANT_HURT;   // turoth and kurask: leaf-bladed weapons, broad ammo, Magic Dart only
			}
		}
		if (style == Style.MELEE && golem && (w.startsWith("barronite mace") || w.startsWith("granite hammer")))
		{
			double f = w.startsWith("granite hammer") ? 1.3 : 1.15;
			acc *= f;
			dmg *= f;
		}
		return acc == 1 && dmg == 1 ? NO_BONUS : new double[]{acc, dmg};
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
	private static final java.util.Set<String> COX_BOSSES = java.util.Set.of("Great Olm", "Tekton", "Vasa Nistirio",
		"Vespula", "Muttadile", "Vanguard", "Ice demon");

	/**
	 * The twisted bow's {accuracy %, damage %} against a monster: it grows with the target's magic level (capped at 250,
	 * 350 in the Chambers of Xeric), accuracy to at most 140% and damage to at most 250% (215% at 250 magic).
	 */
	static int[] twistedBow(Monster m)
	{
		boolean cox = COX_BOSSES.contains(m.name) || "Chambers of Xeric".equals(m.part());
		int magic = Math.min(m.magicLevel, cox ? 350 : 250);
		int t = 3 * magic / 10;
		int acc = 140 + (10 * t - 10) / 100 - (t - 100) * (t - 100) / 100;
		int dmg = 250 + (10 * t - 14) / 100 - (t - 140) * (t - 140) / 100;
		return new int[]{Math.max(0, Math.min(acc, 140)), Math.max(0, Math.min(dmg, 250))};
	}

	/**
	 * A corpbane weapon: on stab it does full damage to the Corporeal Beast. The Wiki's list: spears (not hastae or the
	 * lance), halberds, Osmumten's fang and the Thunder khopesh.
	 */
	static boolean corpbane(GearItem w)
	{
		if (w == null)
		{
			return false;
		}
		String n = w.name.toLowerCase(Locale.ROOT);
		return w.style.equals("Polearm") || w.style.equals("Spear") && n.contains("spear")
			|| n.startsWith("osmumten's fang") || n.startsWith("thunder khopesh");
	}

	static boolean[] voidSet(GearItem[] set, Style style)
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
