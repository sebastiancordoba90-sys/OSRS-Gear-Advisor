package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Slot;
import java.util.Collections;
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
	/**
	 * Per group, one track per slot: the rungs above what you use there, cheapest first, up to the best you can wear;
	 * tracks ordered by their pick (affordable first, then bang for buck).
	 */
	public final Map<String, List<Track>> tracks;
	/** The pick of every group, best first: what to do next, whatever it's for. */
	public final List<Upgrade> overall;
	/** Coins and platinum tokens you hold (bank, inventory, looting bag), in coins. */
	public final long cash;
	public final Focus focus;
	/** The searched monster's Wiki recommended-equipment tables ("Ranged", "Melee punish"); empty when none. */
	List<String> wikiTables = Collections.emptyList();

	public List<String> wikiTables()
	{
		return wikiTables;
	}

	/** Tries gear on a setup and works out its DPS, on demand; null when levels aren't known yet. */
	public interface Fitting
	{
		/** The setup with the item on (what it displaces taken off); null when it can't go on. */
		List<com.gearadvisor.data.GearItem> tryOn(String style, List<com.gearadvisor.data.GearItem> setup,
			com.gearadvisor.data.GearItem item);

		double dps(String style, List<com.gearadvisor.data.GearItem> setup);

		/** Which of the searched monster's Wiki tables the style's setup follows (its index), or -1: the DPS pick. */
		int table(String style);
	}

	Fitting fitting;

	/** Trying gear on, or null before your levels are known. */
	public Fitting fitting()
	{
		return fitting;
	}

	/** Builds a slot's progression tree on demand ("Melee", WEAPON); null when levels aren't known yet. */
	java.util.function.BiFunction<String, com.gearadvisor.data.Slot, Progression> paths;

	/** The whole progression for one combat style's slot, weakest step first; null when it can't be worked out. */
	public Progression progression(String style, com.gearadvisor.data.Slot slot)
	{
		return paths == null ? null : paths.apply(style, slot);
	}

	Analysis(PlayerState player, Map<Slot, List<Owned>> gear, List<Suggestion> redundant, List<Suggestion> kept,
		List<Setup> setups, Map<String, List<Upgrade>> upgrades)
	{
		this(player, gear, redundant, kept, setups, upgrades, Collections.emptyMap(), Collections.emptyList(), 0,
			Focus.OVERALL);
	}

	Analysis(PlayerState player, Map<Slot, List<Owned>> gear, List<Suggestion> redundant, List<Suggestion> kept,
		List<Setup> setups, Map<String, List<Upgrade>> upgrades, Map<String, List<Track>> tracks, List<Upgrade> overall,
		long cash, Focus focus)
	{
		this.tracks = tracks;
		this.overall = overall;
		this.cash = cash;
		this.focus = focus;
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
		/** The special attack weapon you'd bring (owned, usable here); null when none. */
		public final GearItem spec;
		/** Spec weapons worth bringing, the Wiki's order: yours and ones to get. */
		public final List<Spec> specs;

		Setup(String style, double dps, List<GearItem> items, String prayer)
		{
			this(style, dps, items, prayer, null, Collections.emptyList());
		}

		Setup(String style, double dps, List<GearItem> items, String prayer, GearItem spec, List<Spec> specs)
		{
			this.style = style;
			this.dps = dps;
			this.items = items;
			this.prayer = prayer;
			this.spec = spec;
			this.specs = specs;
		}
	}

	/** A special attack weapon for a setup: its energy and effect are on the item. */
	public static final class Spec
	{
		public final GearItem item;
		public final boolean owned;
		/** Its tier in the searched monster's Wiki table (0 best); -1 when the table doesn't name it. */
		public final int tier;
		/** Why it can't be the one, or what it costs you to use ("Two-handed: your shield comes off"); null when none. */
		public final String note;
		public final boolean usable;
		/** Its GE price when you don't own it; 0 when unknown or untradeable. */
		public final long price;

		Spec(GearItem item, boolean owned, int tier, String note, boolean usable, long price)
		{
			this.item = item;
			this.owned = owned;
			this.tier = tier;
			this.note = note;
			this.usable = usable;
			this.price = price;
		}
	}

	/**
	 * One slot's progression: "Head, now Neitiznot faceguard: Serpentine helm → Oathplate helm". Each rung does more than
	 * the one before and costs more; skip ahead as far as you like. The pick is the best bang for buck you can afford
	 * (else the cheapest rung).
	 */
	public static final class Track
	{
		public final String group;
		public final String slot;
		public final List<GearItem> from;
		public final List<Upgrade> rungs;
		public final Upgrade pick;

		Track(String group, String slot, List<GearItem> from, List<Upgrade> rungs, Upgrade pick)
		{
			this.group = group;
			this.slot = slot;
			this.from = from;
			this.rungs = rungs;
			this.pick = pick;
		}

		@Override
		public String toString()
		{
			return group + " · " + slot + " (now " + from + "): " + rungs;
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
		/** What the stack would bring in (GE after tax, dismantled parts, or alch); 0 when unknown. */
		public final long value;

		Owned(GearItem item, long quantity, List<Purpose> purposes, TierTag tier)
		{
			this(item, quantity, purposes, tier, 0);
		}

		Owned(GearItem item, long quantity, List<Purpose> purposes, TierTag tier, long value)
		{
			this.item = item;
			this.quantity = quantity;
			this.purposes = purposes;
			this.tier = tier;
			this.value = value;
		}

		/** Whether one of its purposes is this role. */
		public boolean does(Purpose.Role role)
		{
			for (Purpose p : purposes)
			{
				if (p.role == role)
				{
					return true;
				}
			}
			return false;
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
		/** How to get rid of it and what that brings in (redundant items once prices are in; else null). */
		public final Upgrade.Step worth;

		Suggestion(GearItem item, long quantity, List<GearItem> beatenBy, List<Purpose> purposes, Disposal disposal,
			String keptBecause)
		{
			this(item, quantity, beatenBy, purposes, disposal, keptBecause, null);
		}

		Suggestion(GearItem item, long quantity, List<GearItem> beatenBy, List<Purpose> purposes, Disposal disposal,
			String keptBecause, Upgrade.Step worth)
		{
			this.worth = worth;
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
