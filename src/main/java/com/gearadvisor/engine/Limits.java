package com.gearadvisor.engine;

/**
 * Your filters on upgrades: a coin budget (mains: net cost after sales) and a time limit (ironmen: expected hours).
 * Upgrades over the limit are left out of the ranking; ones whose cost is unknown still show.
 */
public final class Limits
{
	public static final Limits NONE = new Limits(0, 0);

	public final long budgetGp;    // 0 = no limit
	public final double maxHours;  // 0 = no limit

	public Limits(long budgetGp, double maxHours)
	{
		this.budgetGp = Math.max(0, budgetGp);
		this.maxHours = Math.max(0, maxHours);
	}

	boolean allows(Upgrade u)
	{
		if (budgetGp > 0 && u.netGp != Long.MIN_VALUE && u.netGp > budgetGp)
		{
			return false;
		}
		return maxHours <= 0 || Double.isNaN(u.hours) || u.hours <= maxHours;
	}
}
