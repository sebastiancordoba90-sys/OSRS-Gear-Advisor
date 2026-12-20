package com.gearadvisor.data;

/** One way to obtain an item: a drop, a shop or a recipe. Fields not used by a type are 0, null or empty. */
public final class Source
{
	public enum Type
	{
		DROP, SHOP, MAKE
	}

	public final Type type;
	public final String from;       // monster, activity or shop (interned); null for recipes
	public final float chance;      // drop chance per kill; 0 when the Wiki gives no number
	public final short level;       // the dropping monster's combat level; 0 when unknown
	public final int price;         // shop price, in currency
	public final String currency;   // shop currency (interned): Coins, Tokkul, ...
	public final String[] materials;
	public final short[] quantities;
	public final int[] materialIds;  // parallel to materials; 0 when the Wiki gave no id
	public final byte[] skills;     // indexes into Skills.NAMES
	public final byte[] levels;

	Source(Type type, String from, float chance, short level, int price, String currency, String[] materials,
		short[] quantities, int[] materialIds, byte[] skills, byte[] levels)
	{
		this.type = type;
		this.from = from;
		this.chance = chance;
		this.level = level;
		this.price = price;
		this.currency = currency;
		this.materials = materials;
		this.quantities = quantities;
		this.materialIds = materialIds;
		this.skills = skills;
		this.levels = levels;
	}
}
