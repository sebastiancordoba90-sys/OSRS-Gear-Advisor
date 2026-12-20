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
		SELL("Sell"), ALCH("Alch"), DROP("Drop"), BUY("Buy"), SHOP("Shop"), MAKE("Make"), KILL("Kill"), NEED("Need"),
		QUEST("Quest");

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

		Step(Kind kind, String what, long gp, double hours)
		{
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

	public final String group;      // "Melee", "Ranged", "Magic", or a skill name
	public final GearItem target;
	public final double gain;       // combat: DPS fraction (0.118); tools: ladder steps; outfits: XP %
	public final String gainLabel;  // "+11.8% melee DPS", "+2 tiers", "+0.8% XP"
	public final List<Step> steps;
	public final long netGp;        // gp paid minus gp received; Long.MIN_VALUE when the path has no gp price
	public final double hours;      // effort; NaN when unknown
	public final double score;      // gain per million gp (mains) or per hour (ironmen); -1 when it can't be ranked

	Upgrade(String group, GearItem target, double gain, String gainLabel, List<Step> steps, long netGp, double hours,
		double score)
	{
		this.group = group;
		this.target = target;
		this.gain = gain;
		this.gainLabel = gainLabel;
		this.steps = steps;
		this.netGp = netGp;
		this.hours = hours;
		this.score = score;
	}

	/** "Net cost 1.35m", "≈ 6.8 h", "Free: the sales pay for it", "Cost unknown". */
	public String costLabel()
	{
		if (netGp != Long.MIN_VALUE && netGp > 0)
		{
			return "Net cost " + gp(netGp).replace("−", "") + (hours > 0 ? " · ≈ " + hours(hours) : "");
		}
		if (netGp != Long.MIN_VALUE && netGp <= 0)
		{
			return netGp < 0 ? "Profit " + gp(-netGp) + ": the sales pay for it" : "Free";
		}
		if (!Double.isNaN(hours))
		{
			return "≈ " + hours(hours);
		}
		return "Cost unknown";
	}

	@Override
	public String toString()
	{
		return group + ": " + target.name + " " + gainLabel + " · " + costLabel() + " " + steps;
	}

	/** "+18.5k", "−1.43m", "+950". */
	static String gp(long v)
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
