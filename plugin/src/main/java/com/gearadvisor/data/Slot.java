package com.gearadvisor.data;

/** Equipment slots, as the Wiki names them in infobox_bonuses.equipment_slot. */
public enum Slot
{
	HEAD("head", "Head"), CAPE("cape", "Cape"), NECK("neck", "Neck"), AMMO("ammo", "Ammo"),
	WEAPON("weapon", "Weapon"), TWO_HANDED("2h", "Two-handed"), SHIELD("shield", "Shield"), BODY("body", "Body"),
	LEGS("legs", "Legs"), HANDS("hands", "Hands"), FEET("feet", "Feet"), RING("ring", "Ring"), OTHER("", "Other");

	private final String wiki;
	private final String label;

	Slot(String wiki, String label)
	{
		this.wiki = wiki;
		this.label = label;
	}

	public String label()
	{
		return label;
	}

	public static Slot fromWiki(String s)
	{
		for (Slot slot : values())
		{
			if (slot.wiki.equalsIgnoreCase(s))
			{
				return slot;
			}
		}
		return OTHER;
	}
}
