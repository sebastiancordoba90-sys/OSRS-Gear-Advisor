package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;
import java.util.List;

/**
 * One slot's whole progression for a combat style, weakest step first: "Bronze scimitar … Abyssal whip … Soulreaper
 * axe". Each step groups items that do about the same; the first is the strongest of them, the rest are alternatives.
 * With a searched monster whose Wiki table covers the slot, the steps are that table's tiers instead.
 */
public final class Progression
{
	/** One item on the tree. */
	public static final class Node
	{
		public final GearItem item;
		public final boolean owned;
		public final boolean worn;       // in your best set for the style now
		public final double gain;        // DPS change against what you wear now (0.12 = +12%); NaN when unknown
		public final String cost;        // "1.43m", "Untradeable · drop: Vorkath", ...
		public final String needs;       // unmet levels and quests ("85 Ranged, Song of the Elves"); null when none

		Node(GearItem item, boolean owned, boolean worn, double gain, String cost, String needs)
		{
			this.item = item;
			this.owned = owned;
			this.worn = worn;
			this.gain = gain;
			this.cost = cost;
			this.needs = needs;
		}

		@Override
		public String toString()
		{
			return item.name + (worn ? " [worn]" : owned ? " [owned]" : "");
		}
	}

	/** Items that do about the same: the strongest first. */
	public static final class Step
	{
		public final String label;       // "Wiki tier 2 of 4", "+12% to +15% DPS"
		public final List<Node> nodes;
		public final int more;           // alternatives left out

		Step(String label, List<Node> nodes, int more)
		{
			this.label = label;
			this.nodes = nodes;
			this.more = more;
		}

		@Override
		public String toString()
		{
			return label + " " + nodes;
		}
	}

	public final String style;           // "Melee"
	public final String slot;            // "Weapon"
	public final String basis;           // "The Wiki's tiers vs Doom", "DPS vs bosses"
	public final List<Step> steps;       // weakest first
	public final int here;               // the step with what you wear now; -1 when the slot is empty or off the tree
	public final int earlier;            // steps below the shown ones, left out
	public final String note;            // shown above the tree; null when none

	Progression(String style, String slot, String basis, List<Step> steps, int here, int earlier, String note)
	{
		this.style = style;
		this.slot = slot;
		this.basis = basis;
		this.steps = steps;
		this.here = here;
		this.earlier = earlier;
		this.note = note;
	}

	@Override
	public String toString()
	{
		return style + " · " + slot + " (" + basis + ", here " + here + "): " + steps;
	}
}
