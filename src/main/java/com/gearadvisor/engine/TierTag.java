package com.gearadvisor.engine;

/**
 * Where an owned item sits on a progression ladder: "Melee · Body · Mid 4/9" or "Mining · Tool · 5/8". When the item
 * isn't on the ladder its place is estimated from its stats and shown with a "~" and no rank.
 */
public final class TierTag
{
	public final String purpose;    // Purpose.label()
	public final String ladder;     // ladder key
	public final String tier;       // early, mid, late, end; null for ladders without tiers
	public final int rank, of;      // 1-based rank within the tier (or ladder) and its size; 0 when estimated
	public final boolean estimated;

	TierTag(String purpose, String ladder, String tier, int rank, int of, boolean estimated)
	{
		this.purpose = purpose;
		this.ladder = ladder;
		this.tier = tier;
		this.rank = rank;
		this.of = of;
		this.estimated = estimated;
	}

	/** "Mid 4/9", "~Late", "5/8". */
	public String place()
	{
		String t = tier == null ? "" : Character.toUpperCase(tier.charAt(0)) + tier.substring(1);
		if (estimated)
		{
			return "~" + t;
		}
		return (t.isEmpty() ? "" : t + " ") + rank + "/" + of;
	}

	@Override
	public String toString()
	{
		return purpose + " · " + place();
	}
}
