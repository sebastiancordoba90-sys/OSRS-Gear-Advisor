package com.gearadvisor.data;

import java.util.Collections;
import java.util.Map;

/**
 * One of the Wiki's recommended-equipment tables for a monster (its Strategies page): a style, the table's label
 * ("Melee", "Phase 1 Melee", ...) and, per slot, tiers from best down; each tier is the items it names as equals.
 */
public final class Rec
{
	public final String style;
	public final String label;
	private final Map<Slot, int[][]> tiers;
	private final int[][] special;

	Rec(String style, String label, Map<Slot, int[][]> tiers, int[][] special)
	{
		this.style = style;
		this.label = label;
		this.tiers = Collections.unmodifiableMap(tiers);
		this.special = special;
	}

	/** The special attack weapons the table brings, best tier first (an Elder maul beside a ranged setup too). */
	public int[][] special()
	{
		return special;
	}

	/** The slot's tiers, best first; empty when the table leaves the slot out. */
	public int[][] tiers(Slot slot)
	{
		int[][] t = tiers.get(slot == Slot.TWO_HANDED ? Slot.WEAPON : slot);
		return t == null ? new int[0][] : t;
	}

	/** Whether the table says anything about the slot. */
	public boolean covers(Slot slot)
	{
		return tiers.containsKey(slot == Slot.TWO_HANDED ? Slot.WEAPON : slot);
	}

	/** The tier an item is in, 0 best; -1 when the table doesn't name it. */
	public int tierOf(Slot slot, int itemId)
	{
		int[][] t = tiers(slot);
		for (int i = 0; i < t.length; i++)
		{
			for (int id : t[i])
			{
				if (id == itemId)
				{
					return i;
				}
			}
		}
		return -1;
	}

	@Override
	public String toString()
	{
		return label == null ? style : label;
	}
}
