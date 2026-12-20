package com.gearadvisor.data;

/**
 * One equippable item from the bundled dataset. Fields are compact on purpose (shorts, interned strings, page stored only
 * when it differs from the name): the whole dataset should stay a few MB of heap.
 */
public final class GearItem
{
	public static final int STAB = 0, SLASH = 1, CRUSH = 2, MAGIC = 3, RANGED = 4;

	public final int id;
	public final String name;
	private final String page;      // null when the Wiki page is the item name
	public final Slot slot;
	public final short[] atk;       // attack bonuses: stab, slash, crush, magic, ranged
	public final short[] def;       // defence bonuses, same order
	public final short str, rstr, prayer;
	public final float mdmg;        // magic damage %
	public final byte speed, range; // weapon attack speed (ticks) and range (tiles)
	public final String style;      // weapon category (Whip, Bow, Staff, ...), interned
	public final boolean tradeable, members;
	public final int buyLimit;

	GearItem(int id, String name, String page, Slot slot, short[] atk, short[] def, short str, short rstr, short prayer,
		float mdmg, byte speed, byte range, String style, boolean tradeable, boolean members, int buyLimit)
	{
		this.id = id;
		this.name = name;
		this.page = page == null || page.equals(name) ? null : page;
		this.slot = slot;
		this.atk = atk;
		this.def = def;
		this.str = str;
		this.rstr = rstr;
		this.prayer = prayer;
		this.mdmg = mdmg;
		this.speed = speed;
		this.range = range;
		this.style = style;
		this.tradeable = tradeable;
		this.members = members;
		this.buyLimit = buyLimit;
	}

	public String page()
	{
		return page != null ? page : name;
	}

	@Override
	public String toString()
	{
		return name + " (" + id + ")";
	}
}
