package com.gearadvisor.data;

import java.util.Collections;
import java.util.List;

/** A monster's defensive side, for the DPS model and ironman time to kill. */
public final class Monster
{
	public static final int STAB = 0, SLASH = 1, CRUSH = 2, MAGIC = 3, LIGHT = 4, STANDARD = 5, HEAVY = 6;

	public final String name;
	public final int combatLevel, hitpoints, defenceLevel, magicLevel;
	public final short[] def;          // stab, slash, crush, magic, light ranged, standard ranged, heavy ranged
	public final String[] attributes;  // demon, dragon, undead, ...
	public final boolean reference;    // one of the general reference monsters
	/** Content it stands for: {@link #GENERAL}, {@link #SLAYER}, {@link #BOSSING}, ... bits; 0 = none. */
	public final int focus;
	/** The styles that can hit it ({@link #HIT_MELEE} | {@link #HIT_RANGED} | {@link #HIT_MAGIC} bits); every style when 0. */
	public final int styles;

	public static final int GENERAL = 1, SLAYER = 2, BOSSING = 4, RAIDS = 8, WILDERNESS = 16;
	public static final String[] FOCUS_NAMES = {"General", "Slayer", "Bossing", "Raids", "Wilderness"};
	public static final int HIT_MELEE = 1, HIT_RANGED = 2, HIT_MAGIC = 4;
	public static final String[] STYLE_NAMES = {"melee", "ranged", "magic"};

	Monster(String name, int combatLevel, int hitpoints, int defenceLevel, int magicLevel, short[] def,
		String[] attributes, boolean reference)
	{
		this(name, combatLevel, hitpoints, defenceLevel, magicLevel, def, attributes, reference, 0, 0);
	}

	/** Elemental weakness (air, water, earth, fire) and its size in percent; null and 0 when none. */
	String weak;
	int weakPct;
	/** The raid or minigame it's fought in ("Chambers of Xeric") when it isn't a fight of its own; else null. */
	String part;
	boolean task;

	/** A slayer master can assign it (the Corporeal Beast: no), so a slayer helmet's bonus can apply. */
	public boolean task()
	{
		return task;
	}

	public String part()
	{
		return part;
	}
	/** The Wiki's recommended-equipment tables for it, in page order. */
	List<Rec> recs = Collections.emptyList();

	/** In the Wiki's Bosses category. */
	private final boolean wikiBoss;

	Monster(String name, int combatLevel, int hitpoints, int defenceLevel, int magicLevel, short[] def,
		String[] attributes, boolean reference, int focus, int styles)
	{
		this(name, combatLevel, hitpoints, defenceLevel, magicLevel, def, attributes, reference, focus, styles, false);
	}

	Monster(String name, int combatLevel, int hitpoints, int defenceLevel, int magicLevel, short[] def,
		String[] attributes, boolean reference, int focus, int styles, boolean boss)
	{
		this.wikiBoss = boss;
		this.focus = focus;
		this.styles = styles;
		this.name = name;
		this.combatLevel = combatLevel;
		this.hitpoints = hitpoints;
		this.defenceLevel = defenceLevel;
		this.magicLevel = magicLevel;
		this.def = def;
		this.attributes = attributes;
		this.reference = reference;
		int k = 0;
		for (int i = 0; i < KINDS.length; i++)
		{
			for (String a : attributes)
			{
				k |= a.equals(KINDS[i]) ? 1 << i : 0;
			}
		}
		this.kinds = k;
		this.hotFloor = HOT_FLOOR.contains(name);
		this.corp = name.equals("Corporeal Beast");
	}

	/**
	 * The Karuulm Slayer Dungeon's own monsters: past its entrance the floor burns you unless you wear boots of stone,
	 * brimstone or granite, or have done the Kourend &amp; Kebos elite diary. (Its greater demons, fire giants and
	 * hellhounds live elsewhere too, so they aren't held to it.)
	 */
	private static final java.util.Set<String> HOT_FLOOR = java.util.Set.of("Alchemical Hydra", "Hydra", "Wyrm", "Drake",
		"Sulphur Lizard");
	/** The Corporeal Beast: melee and ranged do half damage unless a corpbane weapon stabs. */
	public final boolean corp;
	/** Fought on the Karuulm Slayer Dungeon's burning floor ({@link #HOT_FLOOR}). */
	public final boolean hotFloor;

	public static boolean onHotFloor(String name)
	{
		return HOT_FLOOR.contains(name);
	}

	/** Attributes the DPS model asks about on every hit, as bits of {@link #kinds}. */
	private static final String[] KINDS = {"undead", "demon", "dragon", "kalphite", "vampyre1", "vampyre2", "vampyre3",
		"leafy", "golem"};
	private final int kinds;

	/** Whether it has any attribute the DPS model asks about (undead, demon, vampyre, leafy, ...). */
	public boolean typed()
	{
		return kinds != 0;
	}

	/** A boss: in the Wiki's Bosses category, or listed under Bossing, Raids or Wilderness. */
	public boolean boss()
	{
		return wikiBoss || (focus & (BOSSING | RAIDS | WILDERNESS)) != 0;
	}

	/** Whether it has this attribute ("undead", "demon", "dragon", "kalphite", ...). */
	public boolean is(String attribute)
	{
		for (int i = 0; i < KINDS.length; i++)
		{
			if (KINDS[i].equals(attribute))
			{
				return (kinds & 1 << i) != 0;
			}
		}
		for (String a : attributes)
		{
			if (a.equals(attribute))
			{
				return true;
			}
		}
		return false;
	}

	/** Its elemental weakness (air, water, earth or fire), or null. */
	public String weakness()
	{
		return weak;
	}

	/** How much more elemental spells of its weakness hit, in percent. */
	public int weaknessPercent()
	{
		return weakPct;
	}

	/** The Wiki's recommended-equipment tables for it, in page order (the main style first); empty when none. */
	public List<Rec> recs()
	{
		return recs;
	}

	/**
	 * Out of melee reach, yet a halberd's reach gets there: the Wiki brings a melee setup with one (Kree'arra).
	 */
	boolean halberd;

	public boolean halberdReach()
	{
		return halberd;
	}

	/** Whether a style can hit it ({@link #HIT_MELEE}, {@link #HIT_RANGED} or {@link #HIT_MAGIC}). */
	public boolean hitBy(int style)
	{
		return styles == 0 || (styles & style) != 0;
	}

	@Override
	public String toString()
	{
		return name + " (level " + combatLevel + ")";
	}
}
