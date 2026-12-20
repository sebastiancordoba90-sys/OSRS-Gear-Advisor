package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Slot;
import java.util.List;
import java.util.Map;

/** The result of one analysis of what you own. Immutable; built off the client thread and handed to the UI. */
public final class Analysis
{
	public final PlayerState player;
	/** Your gear by slot, each slot sorted by name. */
	public final Map<Slot, List<Owned>> gear;
	/** Items made redundant by better ones you own and can wear. */
	public final List<Suggestion> redundant;
	/** Items that would be redundant but are kept, with the reason: "Used to make Avernic defender". */
	public final List<Suggestion> kept;

	/** Your best owned set per combat style (Melee, Ranged, Magic) and its DPS. Empty while levels are unknown. */
	public final List<Setup> setups;
	/**
	 * Upgrades per group ("Melee", "Ranged", "Magic", then skills A–Z), best bang for buck first, then up to two with
	 * no known cost. Empty while levels are unknown.
	 */
	public final Map<String, List<Upgrade>> upgrades;

	Analysis(PlayerState player, Map<Slot, List<Owned>> gear, List<Suggestion> redundant, List<Suggestion> kept,
		List<Setup> setups, Map<String, List<Upgrade>> upgrades)
	{
		this.player = player;
		this.gear = gear;
		this.redundant = redundant;
		this.kept = kept;
		this.setups = setups;
		this.upgrades = upgrades;
	}

	/** "Melee: 5.7 DPS (Piety): Abyssal whip, Dragon defender, ..." */
	public static final class Setup
	{
		public final String style;
		public final double dps;          // average over the reference monsters
		public final List<GearItem> items;
		public final String prayer;

		Setup(String style, double dps, List<GearItem> items, String prayer)
		{
			this.style = style;
			this.dps = dps;
			this.items = items;
			this.prayer = prayer;
		}
	}

	public int gearCount()
	{
		return gear.values().stream().mapToInt(List::size).sum();
	}

	/** One item you own: its purposes and where it sits on its best ladder. */
	public static final class Owned
	{
		public final GearItem item;
		public final long quantity;
		public final List<Purpose> purposes;
		public final TierTag tier;   // null when no ladder fits

		Owned(GearItem item, long quantity, List<Purpose> purposes, TierTag tier)
		{
			this.item = item;
			this.quantity = quantity;
			this.purposes = purposes;
			this.tier = tier;
		}
	}

	/** "Rune scimitar: Abyssal whip is better for Melee (slash) · Weapon. Sell on the Grand Exchange." */
	public static final class Suggestion
	{
		public final GearItem item;
		public final long quantity;
		public final List<GearItem> beatenBy;
		public final List<Purpose> purposes;
		public final Disposal disposal;   // null for kept items
		public final String keptBecause;  // null for redundant items

		Suggestion(GearItem item, long quantity, List<GearItem> beatenBy, List<Purpose> purposes, Disposal disposal,
			String keptBecause)
		{
			this.item = item;
			this.quantity = quantity;
			this.beatenBy = beatenBy;
			this.purposes = purposes;
			this.disposal = disposal;
			this.keptBecause = keptBecause;
		}

		/** "Abyssal whip is better for Melee (slash) · Weapon". */
		public String reason()
		{
			StringBuilder by = new StringBuilder();
			for (int i = 0; i < beatenBy.size(); i++)
			{
				by.append(i == 0 ? "" : i == beatenBy.size() - 1 ? " and " : ", ").append(beatenBy.get(i).name);
			}
			StringBuilder on = new StringBuilder();
			for (int i = 0; i < purposes.size(); i++)
			{
				on.append(i == 0 ? "" : ", ").append(purposes.get(i).label());
			}
			return by + (beatenBy.size() == 1 ? " is" : " are") + " better for " + on;
		}

		@Override
		public String toString()
		{
			return item.name + ": " + reason() + (disposal != null ? ". " + disposal.label : ". Kept: " + keptBecause);
		}
	}
}
