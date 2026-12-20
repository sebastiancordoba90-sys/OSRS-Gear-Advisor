package com.gearadvisor.data;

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

	Monster(String name, int combatLevel, int hitpoints, int defenceLevel, int magicLevel, short[] def,
		String[] attributes, boolean reference, int focus, int styles)
	{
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
	}

	/** A boss: listed under Bossing, Raids or Wilderness (the Wilderness list is its bosses). */
	public boolean boss()
	{
		return (focus & (BOSSING | RAIDS | WILDERNESS)) != 0;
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
