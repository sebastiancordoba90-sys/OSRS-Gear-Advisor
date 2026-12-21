package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;
import java.util.List;

/**
 * One suggested upgrade and the full path to it:
 * <pre>
 * Sell  Rune scimitar           +18.5k   (GE, after 2% tax)
 * Buy   Abyssal whip          −1.43m
 * Net cost 1.35m · +11.8% melee DPS
 * </pre>
 * Mains pay in gp (net of what the upgrade lets you sell); ironmen pay in hours of effort (and shop coins).
 */
public final class Upgrade
{
	public enum Kind
	{
		SELL("Sell"), DISMANTLE("Dismantle"), ALCH("Alch"), DROP("Drop"), BUY("Buy"), SHOP("Shop"), MAKE("Make"),
		KILL("Kill"), NEED("Need"), QUEST("Quest");

		public final String label;

		Kind(String label)
		{
			this.label = label;
		}
	}

	/** One line of the path: "Buy Abyssal whip −1.43m", "Kill Abyssal demon ×512 ≈ 6.8 h". */
	public static final class Step
	{
		public final Kind kind;
		public final String what;
		public final long gp;        // + received, − paid; 0 when not about coins
		public final double hours;   // effort; 0 when none
		public final int itemId;     // the item it's about, for an icon; 0 when none (a quest, a kill)

		Step(Kind kind, String what, long gp, double hours)
		{
			this(kind, what, gp, hours, 0);
		}

		Step(Kind kind, String what, long gp, double hours, int itemId)
		{
			this.itemId = itemId;
			this.kind = kind;
			this.what = what;
			this.gp = gp;
			this.hours = hours;
		}

		@Override
		public String toString()
		{
			return kind.label + " " + what + (gp != 0 ? " " + gp(gp) : "") + (hours > 0 ? " ≈ " + hours(hours) : "");
		}
	}

	/** Whether your coins cover the price: now, once you sell what this slot no longer needs, or not yet. */
	public enum Afford
	{
		NOW, WITH_SALES, SHORT
	}

	public final String group;      // "Melee", "Ranged", "Magic", or a skill name
	public final String slot;       // the track it sits on: "Head", "Weapon", "Pickaxe", "Outfit · Body"
	public final List<GearItem> from;   // what you use there now (empty when nothing)
	public final GearItem target;
	public final double gain;       // combat: DPS fraction (0.118); tools: ladder steps; outfits: XP %
	public final String gainLabel;  // "+11.8% melee DPS", "+2 tiers", "+0.8% XP"
	public final List<Step> steps;  // how to get it: buy, shop, make, kill (after any unfinished quests)
	/**
	 * What you can sell from this slot to pay for it: the items it replaces, then ones already unused there. Each
	 * step's gp is what it brings in.
	 */
	public final List<Step> sales;
	public final long price;        // coins to get it (GE, shop or parts); Long.MIN_VALUE when unknown
	public final long netGp;        // price minus what the items it replaces bring in; Long.MIN_VALUE when unknown
	public final double hours;      // effort; NaN when unknown
	public final double score;      // gain per million gp (mains) or per hour (ironmen); -1 when it can't be ranked
	public final Afford afford;
	public final long shortfall;    // coins still missing after cash and sales (SHORT only)
	double dps = Double.NaN;        // combat: the DPS fraction it adds in your set; NaN for skilling

	/** Combat: the DPS it adds in your set (0.091 = +9.1%); NaN for skilling. */
	public double dpsGain()
	{
		return dps;
	}

	Upgrade(String group, String slot, List<GearItem> from, GearItem target, double gain, String gainLabel,
		List<Step> steps, List<Step> sales, long price, long netGp, double hours, double score, Afford afford,
		long shortfall)
	{
		this.slot = slot;
		this.from = from;
		this.sales = sales;
		this.price = price;
		this.afford = afford;
		this.shortfall = shortfall;
		this.group = group;
		this.target = target;
		this.gain = gain;
		this.gainLabel = gainLabel;
		this.steps = steps;
		this.netGp = netGp;
		this.hours = hours;
		this.score = score;
	}

	/** Coins the sales of this slot bring in. */
	public long salesGp()
	{
		long gp = 0;
		for (Step s : sales)
		{
			gp += Math.max(0, s.gp);
		}
		return gp;
	}

	/** "Affordable now", "Affordable if you sell the items below", "Short 12.5m". */
	public String affordLabel()
	{
		switch (afford)
		{
			case NOW:
				return "Affordable now";
			case WITH_SALES:
				return "Affordable if you sell from this slot";
			default:
				return "Short " + gp(shortfall).substring(1) + " after cash and sales";
		}
	}

	/** "Costs 1.43m", "Costs 4k · ≈ 2.5 h", "≈ 6.8 h", "Free", "Cost unknown". */
	public String costLabel()
	{
		if (price != Long.MIN_VALUE && price > 0)
		{
			return "Costs " + gp(price).substring(1) + (hours > 0 ? " · ≈ " + hours(hours) : "");
		}
		if (!Double.isNaN(hours) && hours > 0)
		{
			return "≈ " + hours(hours);
		}
		return price == 0 ? "Free" : "Cost unknown";
	}

	@Override
	public String toString()
	{
		return group + ": " + target.name + " " + gainLabel + " · " + costLabel() + " " + steps;
	}

	/** "+18.5k", "−1.43m", "+950". */
	public static String gp(long v)
	{
		String sign = v < 0 ? "−" : "+";
		long a = Math.abs(v);
		if (a >= 10_000_000)
		{
			return sign + String.format("%.1fm", a / 1e6);
		}
		if (a >= 1_000_000)
		{
			return sign + String.format("%.2fm", a / 1e6);
		}
		if (a >= 10_000)
		{
			return sign + String.format("%.1fk", a / 1e3);
		}
		return sign + a;
	}

	static String hours(double h)
	{
		return h < 1 ? Math.max(1, Math.round(h * 60)) + " min" : String.format("%.1f h", h);
	}
}
