package com.gearadvisor.data;

/** Skill names as the dataset spells them (pipeline Requirements.kt SKILLS); requirements store their index. */
public final class Skills
{
	public static final String[] NAMES = {
		"Attack", "Strength", "Defence", "Ranged", "Prayer", "Magic", "Runecraft", "Hitpoints", "Crafting", "Mining",
		"Smithing", "Fishing", "Cooking", "Firemaking", "Woodcutting", "Agility", "Herblore", "Thieving", "Fletching",
		"Slayer", "Farming", "Construction", "Hunter", "Sailing",
	};

	private Skills()
	{
	}

	/** The index of a skill name, or -1 for a name this version doesn't know (it is then ignored). */
	public static int index(String name)
	{
		for (int i = 0; i < NAMES.length; i++)
		{
			if (NAMES[i].equalsIgnoreCase(name))
			{
				return i;
			}
		}
		return -1;
	}
}
