package com.gearadvisor.data;

/**
 * A ranked list of item families (Wiki pages) for one purpose, worst first. Keys look like "melee/body", "magic/weapon",
 * "melee/special" or "skill:Mining/pickaxe".
 */
public final class Ladder
{
	public static final String[] TIERS = {"early", "mid", "late", "end"};

	public final String key;
	private final String[] pages;
	private final byte[] tiers;   // index into TIERS, -1 when nothing places the item

	Ladder(String key, String[] pages, byte[] tiers)
	{
		this.key = key;
		this.pages = pages;
		this.tiers = tiers;
	}

	public int size()
	{
		return pages.length;
	}

	public String page(int i)
	{
		return pages[i];
	}

	/** The tier name at position i, or null. */
	public String tier(int i)
	{
		return tiers[i] < 0 ? null : TIERS[tiers[i]];
	}

	/** Position of a page on this ladder (0 = weakest), or -1. */
	public int indexOf(String page)
	{
		for (int i = 0; i < pages.length; i++)
		{
			if (pages[i].equals(page))
			{
				return i;
			}
		}
		return -1;
	}
}
