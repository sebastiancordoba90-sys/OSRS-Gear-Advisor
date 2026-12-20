package com.gearadvisor.engine;

/** The account modes, in the order of the game's IRONMAN varbit (1777) values. */
public enum AccountType
{
	MAIN("Main"),
	IRONMAN("Ironman"),
	ULTIMATE("Ultimate ironman"),
	HARDCORE("Hardcore ironman"),
	GROUP("Group ironman"),
	HARDCORE_GROUP("Hardcore group ironman"),
	UNRANKED_GROUP("Unranked group ironman");

	private final String label;

	AccountType(String label)
	{
		this.label = label;
	}

	/** Any ironman mode: no Grand Exchange, so costs are effort and "sell" means alch, shop or drop. */
	public boolean ironman()
	{
		return this != MAIN;
	}

	/** Ultimate ironmen have no bank; their gear is the inventory, worn items and looting bag. */
	public boolean hasBank()
	{
		return this != ULTIMATE;
	}

	public boolean group()
	{
		return this == GROUP || this == HARDCORE_GROUP || this == UNRANKED_GROUP;
	}

	/** The mode for a value of the IRONMAN varbit; unknown values read as a main. */
	public static AccountType fromVarbit(int value)
	{
		AccountType[] all = values();
		return value >= 0 && value < all.length ? all[value] : MAIN;
	}

	@Override
	public String toString()
	{
		return label;
	}
}
