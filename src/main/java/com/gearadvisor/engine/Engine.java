package com.gearadvisor.engine;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Ladder;
import com.gearadvisor.data.OwnedGear;
import com.gearadvisor.data.Slot;
import com.gearadvisor.data.Source;
import com.gearadvisor.engine.Analysis.Owned;
import com.gearadvisor.engine.Analysis.Suggestion;
import com.gearadvisor.engine.Purpose.Role;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tags the gear you own with its progression tier and finds items made redundant by better ones you own. Pure: it
 * reads only the dataset and the snapshot it is given, so it runs off the client thread and is tested without a game.
 * Built once per dataset; the indexes it keeps are small (one entry per ladder rung and per crafting material).
 */
public final class Engine
{
	/** A rung on a ladder. */
	private static final class Rung
	{
		final Ladder ladder;
		final int index;

		Rung(Ladder ladder, int index)
		{
			this.ladder = ladder;
			this.index = index;
		}
	}

	private final Dataset ds;
	private final Map<String, List<Rung>> rungs = new HashMap<>();          // page → its ladder places
	private final Map<String, GearItem> byPage = new HashMap<>();           // ladder pages → an item, for estimates
	private final Map<String, List<GearItem>> madeFrom = new HashMap<>();   // material name → gear made from it
	private final Map<String, GearItem> byName = new HashMap<>();           // item name → item (recipe parts)
	private final Set<Integer> cosmetic = new HashSet<>();                  // ornamented or recoloured copies
	private final Map<String, GearItem> working = new HashMap<>();          // page → a working copy you can get
	private final Map<String, GearItem> anyCopy = new HashMap<>();          // page → any copy you can get

	public Engine(Dataset ds)
	{
		this.ds = ds;
		for (Ladder l : ds.ladders())
		{
			for (int i = 0; i < l.size(); i++)
			{
				rungs.computeIfAbsent(l.page(i), k -> new ArrayList<>(2)).add(new Rung(l, i));
			}
		}
		for (int i = 0; i < ds.size(); i++)
		{
			GearItem item = ds.at(i);
			if (rungs.containsKey(item.page()))
			{
				byPage.putIfAbsent(item.page(), item);
			}
			if (item.name.equals(item.page()))
			{
				byName.put(item.name, item);
			}
			else
			{
				byName.putIfAbsent(item.name, item);
			}
			for (Source s : item.sources)
			{
				if (s.type == Source.Type.MAKE)
				{
					for (String m : s.materials)
					{
						madeFrom.computeIfAbsent(m, k -> new ArrayList<>(1)).add(item);
					}
				}
			}
		}
		for (int i = 0; i < ds.size(); i++)
		{
			GearItem g = ds.at(i);
			if (g.tradeable || g.sources.length > 0)
			{
				anyCopy.putIfAbsent(g.page(), g);
				if (!worn(g))
				{
					working.putIfAbsent(g.page(), g);
				}
			}
		}
		Map<String, GearItem> lower = new HashMap<>();
		for (int i = 0; i < ds.size(); i++)
		{
			GearItem g = ds.at(i);   // the copy on its own page ("Malediction ward"), not one on the (or) page
			lower.merge(g.name.toLowerCase(), g, (had, now) -> !had.name.equals(had.page()) && now.name.equals(now.page())
				? now : had);
		}
		for (int i = 0; i < ds.size(); i++)
		{
			if (isCosmetic(ds.at(i), lower))
			{
				cosmetic.add(ds.at(i).id);
			}
		}
	}

	private static final Pattern ORNAMENT = Pattern.compile("\\s*\\((or|o|g|t|h[1-5]|cr)\\)");

	/**
	 * An ornamented or recoloured copy: another item with the very same stats is named like it without an ornament
	 * ("Dragon scimitar (or)", "Rune platebody (g)", "Trident of the Seas (full) (o)"), or its Wiki page is the
	 * ornamented one ("Malediction ward" on the "Malediction ward (or)" page), or it has a leading word more ("Volcanic
	 * abyssal whip", "Holy sanguinesti staff", "Black slayer helmet (i)"). Never recommended: the plain item does the
	 * same job.
	 */
	private static boolean isCosmetic(GearItem g, Map<String, GearItem> lower)
	{
		String n = g.name.toLowerCase();
		for (String s : new String[]{n, g.page().toLowerCase()})
		{
			Matcher m = ORNAMENT.matcher(s);
			if (m.find() && sameStats(g, lower.get(s.substring(0, m.start()) + s.substring(m.end()))))
			{
				return true;
			}
		}
		for (int at = n.indexOf(' '); at > 0; at = n.indexOf(' ', at + 1))
		{
			if (sameStats(g, lower.get(n.substring(at + 1))))
			{
				return true;
			}
		}
		return false;
	}

	private static boolean sameStats(GearItem a, GearItem b)
	{
		return b != null && b != a && a.slot == b.slot && Arrays.equals(a.atk, b.atk) && Arrays.equals(a.def, b.def)
			&& a.str == b.str && a.rstr == b.rstr && a.mdmg == b.mdmg && a.prayer == b.prayer && a.speed == b.speed;
	}

	private static final Pattern WORN = Pattern.compile("\\((damaged|broken|uncharged|inactive|empty)\\)",
		Pattern.CASE_INSENSITIVE);

	/** A damaged, broken, uncharged, inactive or empty copy. */
	static boolean worn(GearItem g)
	{
		return g.name.indexOf('(') >= 0 && WORN.matcher(g.name).find();
	}

	/**
	 * Whether it's worth suggesting: it can be bought or the Wiki says how to get it, and it isn't a damaged or
	 * uncharged copy of an item whose working copy can be got. When only the uncharged copy can be had ("Eye of Ayak
	 * (uncharged)", dropped by Doom), that copy is the one to get. Bounty Hunter copies ("(bh)") never are.
	 */
	boolean obtainable(GearItem g)
	{
		return (g.tradeable || g.sources.length > 0) && (!worn(g) || !working.containsKey(g.page()))
			&& !g.name.contains("(bh");
	}

	/** g when it can be got; else the copy on its page that can (the uncharged one for a charged staff); or null. */
	GearItem obtainableCopy(GearItem g)
	{
		if (g == null || obtainable(g))
		{
			return g;
		}
		GearItem w = working.get(g.page());
		return w != null ? w : anyCopy.get(g.page());
	}

	/** An ornamented or recoloured copy of another item (see {@link #isCosmetic}). */
	boolean cosmetic(GearItem g)
	{
		return cosmetic.contains(g.id);
	}

	public Dataset dataset()
	{
		return ds;
	}

	/** Every quest the dataset ties to an item, as the Wiki names it. */
	public Set<String> questNames()
	{
		Set<String> out = new HashSet<>();
		for (int i = 0; i < ds.size(); i++)
		{
			Collections.addAll(out, ds.at(i).quests);
		}
		return out;
	}

	/** Item ids an upgrade cost may need a GE price for: tradeable gear and recipe materials. Sorted, no repeats. */
	public int[] pricedIds()
	{
		Set<Integer> ids = new HashSet<>();
		for (int i = 0; i < ds.size(); i++)
		{
			GearItem g = ds.at(i);
			if (g.tradeable)
			{
				ids.add(g.id);
			}
			for (Source s : g.sources)
			{
				for (int m : s.materialIds)
				{
					if (m > 0)
					{
						ids.add(m);
					}
				}
			}
		}
		return ids.stream().mapToInt(Integer::intValue).sorted().toArray();
	}

	/** The item that stands for a ladder page (its first id), or null. */
	GearItem itemOnPage(String page)
	{
		return byPage.get(page);
	}

	/** A gear item by name, preferring the one whose Wiki page has that name; null for non-gear (a recipe part). */
	GearItem itemNamed(String name)
	{
		return byName.get(name);
	}

	/** An analysis without prices: tags and redundancy as usual; upgrade costs only from shops and effort. */
	public Analysis analyse(PlayerState player, int[] ids, int[] qty, Set<String> keep)
	{
		return analyse(player, ids, qty, keep, Prices.NONE);
	}

	/**
	 * @param ids    canonical item ids you own (bank, inventory, worn, looting bag); repeats are merged
	 * @param qty    quantities, parallel to ids
	 * @param keep   names of items you chose to keep: never suggested
	 * @param prices GE prices for upgrade costs (mains)
	 */
	public Analysis analyse(PlayerState player, int[] ids, int[] qty, Set<String> keep, Prices prices)
	{
		return analyse(player, ids, qty, keep, prices, Limits.NONE);
	}

	/** As above, with your budget or time limit applied to the upgrade ranking. */
	public Analysis analyse(PlayerState player, int[] ids, int[] qty, Set<String> keep, Prices prices, Limits limits)
	{
		return analyse(player, ids, qty, keep, prices, limits, Focus.OVERALL);
	}

	static final int COINS = 995, PLATINUM = 13204;   // a platinum token is 1,000 coins

	/** As above, with the Upgrades tab's focus: the monsters and weapon type a combat style is judged on. */
	public Analysis analyse(PlayerState player, int[] ids, int[] qty, Set<String> keep, Prices prices, Limits limits,
		Focus focus)
	{
		long cash = 0;
		for (int i = 0; i < ids.length; i++)
		{
			cash += ids[i] == COINS ? qty[i] : ids[i] == PLATINUM ? 1000L * qty[i] : 0;
		}
		Map<Slot, List<OwnedGear.Entry>> entries = OwnedGear.summarize(ds, ids, qty);
		Map<Slot, List<Owned>> gear = new EnumMap<>(Slot.class);
		Map<String, List<Owned>> bySlot = new HashMap<>();
		Set<String> ownedPages = new HashSet<>();
		entries.forEach((slot, list) ->
		{
			List<Owned> out = new ArrayList<>(list.size());
			for (OwnedGear.Entry e : list)
			{
				List<Purpose> purposes = Roles.of(e.item);
				Owned o = new Owned(e.item, e.quantity, purposes, tier(e.item, purposes),
					Math.max(0, Worth.of(e.item, e.quantity, prices, player.account.ironman()).gp));
				out.add(o);
				bySlot.computeIfAbsent(Purpose.ladderSlot(e.item), k -> new ArrayList<>()).add(o);
				ownedPages.add(e.item.page());
			}
			gear.put(slot, Collections.unmodifiableList(out));
		});

		List<Suggestion> redundant = new ArrayList<>(), kept = new ArrayList<>();
		if (player.levelsKnown())
		{
			for (List<Owned> group : bySlot.values())
			{
				for (Owned a : group)
				{
					Suggestion s = keep.contains(a.item.name) ? null : judge(a, group, player, ownedPages);
					if (s != null)
					{
						(s.disposal != null ? redundant : kept).add(s);
					}
				}
			}
		}
		if (!redundant.isEmpty())
		{   // never sell what's in your best set for some kind of fight: a whip that only loses on stats elsewhere
			List<GearItem> doubtful = new ArrayList<>();
			for (Suggestion s : redundant)
			{
				doubtful.add(s.item);
			}
			Map<Integer, String> best = Upgrades.bestSomewhere(this, player, bySlot, doubtful);
			for (int i = redundant.size() - 1; i >= 0; i--)
			{
				Suggestion s = redundant.get(i);
				String why = best.get(s.item.id);
				if (why != null)
				{
					redundant.remove(i);
					kept.add(new Suggestion(s.item, s.quantity, s.beatenBy, s.purposes, null, why));
				}
			}
		}
		// what each would bring in, most valuable first: the sales that pay for upgrades
		boolean iron = player.account.ironman();
		for (int i = 0; i < redundant.size(); i++)
		{
			Suggestion s = redundant.get(i);
			redundant.set(i, new Suggestion(s.item, s.quantity, s.beatenBy, s.purposes, s.disposal, null,
				Worth.of(s.item, s.quantity, prices, iron)));
		}
		redundant.sort(Comparator.comparingLong((Suggestion s) -> -Math.max(0, s.worth.gp))
			.thenComparing(s -> s.item.slot).thenComparing(s -> s.item.name));
		kept.sort(Comparator.comparing((Suggestion s) -> s.item.slot).thenComparing(s -> s.item.name));

		List<Analysis.Setup> setups = Collections.emptyList();
		Map<String, List<Upgrade>> upgrades = Collections.emptyMap();
		Map<String, List<Analysis.Track>> tracks = Collections.emptyMap();
		List<Upgrade> overall = Collections.emptyList();
		List<String> wiki = Collections.emptyList();
		java.util.function.BiFunction<String, Slot, Progression> paths = null;
		Analysis.Fitting fitting = null;
		if (player.levelsKnown())
		{
			Set<Integer> ownedIds = new HashSet<>();
			for (int i = 0; i < ids.length; i++)
			{
				if (qty[i] > 0)
				{
					ownedIds.add(ids[i]);
				}
			}
			Set<Integer> redundantIds = new HashSet<>();
			for (Suggestion s : redundant)
			{
				redundantIds.add(s.item.id);
			}
			Upgrades u = new Upgrades(this, player, prices, ownedIds, bySlot, redundantIds, keep, limits, focus, cash);
			setups = Collections.unmodifiableList(u.setups());
			Upgrades.Result r = u.run();
			upgrades = Collections.unmodifiableMap(r.upgrades);
			tracks = Collections.unmodifiableMap(r.tracks);
			overall = Collections.unmodifiableList(r.overall);
			wiki = Collections.unmodifiableList(u.wikiStyles());
			paths = (style, slot) ->
			{
				synchronized (u)
				{
					return u.progression(Dps.Style.valueOf(style.toUpperCase(java.util.Locale.ROOT)), slot);
				}
			};
			fitting = new Analysis.Fitting()
			{
				@Override
				public List<GearItem> tryOn(String style, List<GearItem> setup, GearItem item)
				{
					synchronized (u)
					{
						return u.tryOn(Dps.Style.valueOf(style.toUpperCase(java.util.Locale.ROOT)), setup, item);
					}
				}

				@Override
				public double dps(String style, List<GearItem> setup)
				{
					synchronized (u)
					{
						return u.dpsOf(Dps.Style.valueOf(style.toUpperCase(java.util.Locale.ROOT)), setup);
					}
				}

				@Override
				public int table(String style)
				{
					synchronized (u)
					{
						return u.table(Dps.Style.valueOf(style.toUpperCase(java.util.Locale.ROOT)));
					}
				}
			};
		}
		Analysis a = new Analysis(player, Collections.unmodifiableMap(gear), Collections.unmodifiableList(redundant),
			Collections.unmodifiableList(kept), setups, upgrades, tracks, overall, cash, focus);
		a.wikiTables = wiki;
		a.paths = paths;
		a.fitting = fitting;
		return a;
	}

	// ---- redundancy ------------------------------------------------------------------------------------------------

	/**
	 * a is redundant when, for every purpose it has, some other item you own and can wear is at least as good, one of
	 * them is strictly better somewhere, and each of them carries every curated tag a has (set bonus, task bonus,
	 * teleport, outfit...). Special-attack weapons are never redundant. An item still needed to make a better item you
	 * don't have yet is kept. Returns the suggestion (a kept one has no disposal), or null when a stays.
	 */
	/**
	 * Whether adding g could change {@link #judge}'s verdict on a: g must be a candidate for a (wearable, tags allow it)
	 * and at least as good for one of a's jobs; otherwise it never wins a comparison and the verdict stays. Cheap, so an
	 * upgrade's retired items are found without judging the whole slot again for every upgrade.
	 */
	boolean couldRetire(GearItem g, Owned a, PlayerState player)
	{
		if (a.purposes.isEmpty() || a.item.hasTag("special") || !player.canWear(g) || !canReplace(g, a.item))
		{
			return false;
		}
		for (Purpose p : a.purposes)
		{
			if (Roles.compare(p, a.item, g, toolRank(p, a.item), toolRank(p, a.item, g)) >= 0)
			{
				return true;
			}
		}
		return false;
	}

	Suggestion judge(Owned a, List<Owned> sameSlot, PlayerState player, Set<String> ownedPages)
	{
		if (a.purposes.isEmpty() || a.item.hasTag("special") || !a.item.tradeable)
		{
			return null;   // untradeables are never suggested to go: they're earned, and often can't be got back
		}
		List<Owned> candidates = new ArrayList<>();
		for (Owned b : sameSlot)
		{
			if (b != a && player.canWear(b.item) && canReplace(b.item, a.item))
			{
				candidates.add(b);
			}
		}
		if (candidates.isEmpty())
		{
			return null;
		}
		List<GearItem> by = new ArrayList<>(2);
		boolean strict = false;
		for (Purpose p : a.purposes)
		{
			GearItem best = null;
			int bestCmp = -1;
			for (Owned b : candidates)
			{
				int c = Roles.compare(p, a.item, b.item, toolRank(p, a.item), toolRank(p, a.item, b.item));
				// prefer strictly better, then an item already named, so the reason lists as few items as possible
				if (c > bestCmp || (c == bestCmp && c >= 0 && !by.contains(best) && by.contains(b.item)))
				{
					best = b.item;
					bestCmp = c;
				}
			}
			if (bestCmp < 0)
			{
				return null;
			}
			strict |= bestCmp > 0;
			if (!by.contains(best))
			{
				by.add(best);
			}
		}
		if (!strict)
		{
			return null;
		}
		GearItem wanted = betterProduct(a, by, ownedPages);
		if (wanted != null)
		{
			return new Suggestion(a.item, a.quantity, by, a.purposes, null, "Used to make " + wanted.page());
		}
		return new Suggestion(a.item, a.quantity, by, a.purposes, Disposal.of(a.item, player.account), null);
	}

	/**
	 * Whether b may replace a as far as curated tags go: b carries every tag a has (tool tags aside: tools compare by
	 * ladder), and b doesn't use up charges unless a does too, so a crystal pickaxe never retires a dragon pickaxe.
	 */
	static boolean canReplace(GearItem b, GearItem a)
	{
		if (a.slot == Slot.AMMO && !ammoClass(a).equals(ammoClass(b)))
		{
			return false;   // arrows, bolts and javelins are different jobs: bolts never retire arrows
		}
		boolean aCharged = a.hasTag(CHARGED);
		if (b.hasTag(CHARGED) && !aCharged)
		{
			return false;
		}
		for (String t : a.tags)
		{
			if (!t.startsWith("tool:") && !t.equals(CHARGED) && !b.hasTag(t))
			{
				return false;
			}
		}
		return true;
	}

	private static final String CHARGED = "charged";

	/**
	 * What fires it: "arrow", "bolt", "javelin", "dart", ... or the item's own name for blessings and the rest. Bolts
	 * that only one crossbow fires (antler, kebbit, bone, ascension, bolt racks) are classes of their own.
	 */
	static String ammoClass(GearItem g)
	{
		String n = g.name.toLowerCase();
		for (String c : new String[]{"antler bolt", "kebbit bolt", "bone bolt", "ascension bolt", "bolt rack", "arrow",
			"bolt", "javelin", "dart", "knife", "thrownaxe", "chinchompa", "brutal"})
		{
			if (n.contains(c))
			{
				return c;
			}
		}
		return n;
	}

	/** Whether it's something a bow or crossbow fires: arrows, bolts, javelins. */
	static boolean projectile(GearItem g)
	{
		String n = g.name.toLowerCase();
		return n.contains("arrow") || n.contains("bolt") || n.contains("javelin") || n.contains("brutal");
	}

	/**
	 * An item made from a, that you don't own, and that would be strictly better than every item that beats a on a's
	 * first purpose: a dragon defender is kept while you have no avernic defender.
	 */
	private GearItem betterProduct(Owned a, List<GearItem> beaters, Set<String> ownedPages)
	{
		Purpose p = a.purposes.get(0);
		for (GearItem x : madeFrom.getOrDefault(a.item.name, Collections.emptyList()))
		{
			if (ownedPages.contains(x.page()) || !Purpose.ladderSlot(x).equals(p.slot))
			{
				continue;
			}
			boolean beatsAll = true;
			for (GearItem b : beaters)
			{
				if (Roles.compare(p, b, x, toolRank(p, b), toolRank(p, b, x)) <= 0)
				{
					beatsAll = false;
					break;
				}
			}
			if (beatsAll)
			{
				return x;
			}
		}
		return null;
	}

	/** An item's place on the tool ladder for this purpose's skill, or -1 (also -1 for purposes that aren't tools). */
	private int toolRank(Purpose p, GearItem item)
	{
		Ladder l = toolLadder(p, item);
		return l == null ? -1 : l.indexOf(item.page());
	}

	/** b's place on the same tool ladder as a, or -1. */
	private int toolRank(Purpose p, GearItem a, GearItem b)
	{
		Ladder l = toolLadder(p, a);
		return l == null ? -1 : l.indexOf(b.page());
	}

	private Ladder toolLadder(Purpose p, GearItem item)
	{
		if (p.role != Role.TOOL)
		{
			return null;
		}
		String prefix = "skill:" + p.detail + "/";
		for (Rung r : rungs.getOrDefault(item.page(), Collections.emptyList()))
		{
			if (r.ladder.key.startsWith(prefix))
			{
				return r.ladder;
			}
		}
		return null;
	}

	// ---- tiers -----------------------------------------------------------------------------------------------------

	/**
	 * The item's place on the ladder of its first purpose that has one; then any ladder for its slot that lists it;
	 * then an estimate from its stats on its first combat ladder.
	 */
	private TierTag tier(GearItem item, List<Purpose> purposes)
	{
		List<Rung> mine = rungs.getOrDefault(item.page(), Collections.emptyList());
		for (Purpose p : purposes)
		{
			String key = p.ladderKey();
			String toolPrefix = p.role == Role.TOOL ? "skill:" + p.detail + "/" : null;
			for (Rung r : mine)
			{
				if (r.ladder.key.equals(key) || (toolPrefix != null && r.ladder.key.startsWith(toolPrefix)))
				{
					return placed(p.label(), r);
				}
			}
		}
		String slotSuffix = "/" + Purpose.ladderSlot(item);
		for (Rung r : mine)
		{
			if (r.ladder.key.endsWith(slotSuffix))
			{
				return placed(labelOf(r.ladder.key), r);
			}
		}
		for (Purpose p : purposes)
		{
			if (p.role == Role.MELEE || p.role == Role.RANGED || p.role == Role.MAGIC)
			{
				Ladder l = ds.ladder(p.ladderKey());
				return l == null ? null : estimated(p.label(), l, item, p.ladderKey().substring(0, p.ladderKey().indexOf('/')));
			}
		}
		return null;
	}

	private static TierTag placed(String label, Rung r)
	{
		Ladder l = r.ladder;
		String tier = l.tier(r.index);
		if (tier == null)
		{
			return new TierTag(label, l.key, null, r.index + 1, l.size(), false);
		}
		int rank = 0, of = 0;
		for (int i = 0; i < l.size(); i++)
		{
			if (tier.equals(l.tier(i)))
			{
				of++;
				if (i <= r.index)
				{
					rank++;
				}
			}
		}
		return new TierTag(label, l.key, tier, rank, of, false);
	}

	/** The tier of the ladder rung whose stats are nearest above the item's; null when the ladder has no tiers. */
	private TierTag estimated(String label, Ladder l, GearItem item, String style)
	{
		double score = Roles.styleScore(item, style);
		int below = 0;
		for (int i = 0; i < l.size(); i++)
		{
			GearItem m = byPage.get(l.page(i));
			if (m != null && Roles.styleScore(m, style) < score)
			{
				below++;
			}
		}
		String tier = l.size() == 0 ? null : l.tier(Math.min(below, l.size() - 1));
		return tier == null ? null : new TierTag(label, l.key, tier, 0, 0, true);
	}

	/** "melee/body" → "Melee · Body"; "skill:Mining/pickaxe" → "Mining · Pickaxe". */
	static String labelOf(String key)
	{
		String k = key.startsWith("skill:") ? key.substring(6) : key;
		int slash = k.indexOf('/');
		return cap(k.substring(0, slash)) + " · " + cap(k.substring(slash + 1));
	}

	private static String cap(String s)
	{
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}
}
