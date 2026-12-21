package com.gearadvisor.data;

/**
 * One equippable item from the bundled dataset. Fields are compact on purpose (shorts, interned strings, shared empty
 * arrays, page stored only when it differs from the name) so the whole dataset stays a few MB of heap.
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
	public final int alch;          // high alchemy value in coins (0 when it can't be alched)
	public final byte[] reqSkills;  // requirement skills, indexes into Skills.NAMES
	public final byte[] reqLevels;  // parallel to reqSkills
	public final String[] quests;   // quests tied to wearing or obtaining it (interned)
	public final String[] tags;     // curated tags: slayer-task, void-set, teleport, outfit:Mining, tool:Mining, special, ...
	public final Source[] sources;
	public final boolean dismantles; // a Dismantle option gives back its recipe's parts
	/** Special attack energy in %, 0 when it has none; and what the attack does (null when none). */
	public final int specEnergy;
	public final String specText;

	GearItem(Builder b)
	{
		this.dismantles = b.dismantles;
		this.specEnergy = b.specEnergy;
		this.specText = b.specText;
		this.id = b.id;
		this.name = b.name;
		this.page = b.page == null || b.page.equals(b.name) ? null : b.page;
		this.slot = b.slot;
		this.atk = b.atk;
		this.def = b.def;
		this.str = (short) b.str;
		this.rstr = (short) b.rstr;
		this.prayer = (short) b.prayer;
		this.mdmg = b.mdmg;
		this.speed = (byte) b.speed;
		this.range = (byte) b.range;
		this.style = b.style;
		this.tradeable = b.tradeable;
		this.members = b.members;
		this.buyLimit = b.buyLimit;
		this.alch = b.alch;
		this.reqSkills = b.reqSkills;
		this.reqLevels = b.reqLevels;
		this.quests = b.quests;
		this.tags = b.tags;
		this.sources = b.sources;
	}

	public String page()
	{
		return page != null ? page : name;
	}

	/** The level of a skill this item needs (a Skills index), or 0. */
	public int requiredLevel(int skill)
	{
		for (int i = 0; i < reqSkills.length; i++)
		{
			if (reqSkills[i] == skill)
			{
				return reqLevels[i];
			}
		}
		return 0;
	}

	/** The achievement diary tier that gives it, as "Kourend & Kebos Elite"; null when it isn't a diary reward. */
	public String diary()
	{
		for (String t : tags)
		{
			if (t.startsWith("diary:"))
			{
				return t.substring(6);
			}
		}
		return null;
	}

	public boolean hasTag(String tag)
	{
		for (String t : tags)
		{
			if (t.equals(tag))
			{
				return true;
			}
		}
		return false;
	}

	@Override
	public String toString()
	{
		return name + " (" + id + ")";
	}

	/** Collects fields while the dataset is read. */
	static final class Builder
	{
		int id = -1, str, rstr, prayer, speed, range, buyLimit, alch;
		String name = "", page, style = "";
		Slot slot = Slot.OTHER;
		short[] atk = new short[5], def = new short[5];
		float mdmg;
		boolean tradeable, members, dismantles;
		int specEnergy;
		String specText;
		byte[] reqSkills = Dataset.NO_BYTES, reqLevels = Dataset.NO_BYTES;
		String[] quests = Dataset.NO_STRINGS, tags = Dataset.NO_STRINGS;
		Source[] sources = Dataset.NO_SOURCES;
	}
}
