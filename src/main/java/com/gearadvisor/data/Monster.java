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

	Monster(String name, int combatLevel, int hitpoints, int defenceLevel, int magicLevel, short[] def,
		String[] attributes, boolean reference)
	{
		this.name = name;
		this.combatLevel = combatLevel;
		this.hitpoints = hitpoints;
		this.defenceLevel = defenceLevel;
		this.magicLevel = magicLevel;
		this.def = def;
		this.attributes = attributes;
		this.reference = reference;
	}

	@Override
	public String toString()
	{
		return name + " (level " + combatLevel + ")";
	}
}
