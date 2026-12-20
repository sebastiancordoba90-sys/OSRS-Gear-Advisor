package com.gearadvisor.engine;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Ladder;
import com.gearadvisor.data.Monster;
import com.gearadvisor.data.Skills;
import com.gearadvisor.data.Slot;
import com.gearadvisor.data.Source;
import com.gearadvisor.engine.Analysis.Owned;
import com.gearadvisor.engine.Analysis.Suggestion;
import com.gearadvisor.engine.Dps.Style;
import com.gearadvisor.engine.Upgrade.Kind;
import com.gearadvisor.engine.Upgrade.Step;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Upgrades worth making, per combat style and per skill, each with its full path and cost, ranked by "bang for buck":
 * gain per million gp for mains, gain per hour for ironmen.
 * <ul>
 * <li><b>Combat gain</b>: average DPS over the reference monsters, with the upgrade in your best owned set for the
 * style, against that set as it is.</li>
 * <li><b>Main cost</b>: the cheapest of buying it on the GE, buying the parts you're missing and making it, or a coin
 * shop; minus what you get for the items it makes redundant (GE price after tax, or high alch when that pays more).</li>
 * <li><b>Ironman cost</b>: the fastest drop (expected kills × time to kill with your best set + 5 s), coin shop or
 * recipe whose parts you own or can get the same way (one level deep). Items it makes redundant are alched.</li>
 * <li><b>Skilling</b>: tools by steps up their ladder; the standard XP outfits by XP % per piece.</li>
 * </ul>
 */
final class Upgrades
{
	private static final int COSTED = Integer.MAX_VALUE;   // every candidate over MIN_GAIN gets a cost path: a cheap
	                                                     // small gain can be the best bang for buck
	private static final int SHOWN = 5;            // ranked upgrades kept per group
	private static final int UNKNOWN_SHOWN = 2;    // upgrades with no known cost kept per group, after the ranked ones
	private static final double MIN_GAIN = 0.005;  // ignore combat gains under 0.5%
	private static final double SECONDS_PER_KILL_EXTRA = 5;   // respawn, looting, walking
	private static final Map<String, Double> OUTFIT_XP = Map.of("head", 0.4, "body", 0.8, "legs", 0.6, "feet", 0.2);
	private static final double OUTFIT_SET_XP = 0.5;
	private static final int DEFAULT_STACK = 500;  // stack size an ammo upgrade is priced for when you own none

	private final Engine en;
	private final Dataset ds;
	private final PlayerState player;
	private final Prices prices;
	private final Combat combat;
	private final boolean iron;
	private final Set<Integer> ownedIds;
	private final Set<String> ownedNames = new HashSet<>(), ownedPages = new HashSet<>();
	private final Map<String, List<Owned>> bySlot;
	private final Map<Style, Loadouts> loadouts = new EnumMap<>(Style.class);
	private final Map<Style, GearItem[]> base = new EnumMap<>(Style.class);
	private final Map<Style, Double> baseDps = new EnumMap<>(Style.class);
	private final Map<String, Double> monsterDps = new HashMap<>();
	private final Set<Integer> alreadyRedundant;   // already suggested for disposal: not counted again
	private final Set<String> keep;                // you chose to keep these: an upgrade never sells them
	private final Limits limits;

	Upgrades(Engine en, PlayerState player, Prices prices, Set<Integer> ownedIds, Map<String, List<Owned>> bySlot,
		Set<Integer> alreadyRedundant, Set<String> keep, Limits limits)
	{
		this.limits = limits;
		this.en = en;
		this.alreadyRedundant = alreadyRedundant;
		this.keep = keep;
		this.ds = en.dataset();
		this.player = player;
		this.prices = prices;
		this.combat = new Combat(player);
		this.iron = player.account.ironman();
		this.ownedIds = ownedIds;
		this.bySlot = bySlot;
		// per style, the owned items you can wear that do that style's job: a robe never joins the melee search
		Map<Style, List<GearItem>> wearable = new EnumMap<>(Style.class);
		for (Style s : Style.values())
		{
			wearable.put(s, new ArrayList<>());
		}
		for (List<Owned> l : bySlot.values())
		{
			for (Owned o : l)
			{
				ownedNames.add(o.item.name);
				ownedPages.add(o.item.page());
				if (!player.canWear(o.item))
				{
					continue;
				}
				for (Style s : Style.values())
				{
					Purpose.Role role = role(s);
					for (Purpose p : o.purposes)
					{
						if (p.role == role)
						{
							wearable.get(s).add(o.item);
							break;
						}
					}
				}
			}
		}
		for (Style s : Style.values())
		{
			Loadouts lo = new Loadouts(s, wearable.get(s), combat, ds.referenceMonsters());
			loadouts.put(s, lo);
			GearItem[] set = lo.best();
			base.put(s, set);
			baseDps.put(s, lo.dps(set));
		}
	}

	/** Your best owned set per style and its average DPS over the reference monsters. */
	List<Analysis.Setup> setups()
	{
		List<Analysis.Setup> out = new ArrayList<>();
		for (Style s : Style.values())
		{
			List<GearItem> items = new ArrayList<>();
			for (GearItem g : base.get(s))
			{
				if (g != null)
				{
					items.add(g);
				}
			}
			String prayer = s == Style.MELEE ? combat.meleePrayer : s == Style.RANGED ? combat.rangedPrayer
				: combat.magicPrayer;
			out.add(new Analysis.Setup(label(s), baseDps.get(s), Collections.unmodifiableList(items), prayer));
		}
		return out;
	}

	Map<String, List<Upgrade>> run()
	{
		Map<String, List<Upgrade>> out = new LinkedHashMap<>();
		for (Style s : Style.values())
		{
			out.put(label(s), rank(combat(s)));
		}
		Map<String, List<Upgrade>> skills = new TreeMap<>();
		tools(skills);
		outfits(skills);
		skills.forEach((k, v) -> out.put(k, rank(v)));
		return out;
	}

	private static String label(Style s)
	{
		return Character.toUpperCase(s.key.charAt(0)) + s.key.substring(1);
	}

	// ---- combat ----------------------------------------------------------------------------------------------------

	private List<Upgrade> combat(Style s)
	{
		Loadouts lo = loadouts.get(s);
		GearItem[] set = base.get(s);
		double before = baseDps.get(s);
		Map<String, GearItem> family = candidates(s);
		List<Object[]> gains = new ArrayList<>();   // {item, gain}
		for (GearItem g : family.values())
		{
			GearItem[] trial = lo.with(set, g);
			if (trial == null)
			{
				continue;
			}
			double gain = (lo.dps(trial) - before) / Math.max(before, 0.5);
			if (gain > MIN_GAIN)
			{
				gains.add(new Object[]{g, gain});
			}
		}
		gains.sort((a, b) -> Double.compare((double) b[1], (double) a[1]));
		List<Upgrade> out = new ArrayList<>();
		for (int i = 0; i < Math.min(COSTED, gains.size()); i++)
		{
			GearItem g = (GearItem) gains.get(i)[0];
			double gain = (double) gains.get(i)[1];
			out.add(cost(label(s), g, gain, String.format("+%.1f%% %s DPS", gain * 100, s.key)));
		}
		return out;
	}

	/** Items you don't own, can wear now and that do this style's job; one per Wiki page (the cheapest to buy). */
	private Map<String, GearItem> candidates(Style s)
	{
		Purpose.Role role = role(s);
		Map<String, GearItem> family = new HashMap<>();
		for (int i = 0; i < ds.size(); i++)
		{
			GearItem g = ds.at(i);
			if (g.slot == Slot.OTHER || ownedPages.contains(g.page()) || !player.canWear(g) || !hasRole(g, role)
				|| !obtainable(g))
			{
				continue;
			}
			family.merge(g.page(), g, this::preferred);
		}
		return family;
	}

	/** An untradeable item the Wiki gives no way to get is noise, not an upgrade. */
	private static boolean obtainable(GearItem g)
	{
		return g.tradeable || g.sources.length > 0;
	}

	private static Purpose.Role role(Style s)
	{
		return s == Style.MELEE ? Purpose.Role.MELEE : s == Style.RANGED ? Purpose.Role.RANGED : Purpose.Role.MAGIC;
	}

	private static boolean hasRole(GearItem g, Purpose.Role role)
	{
		for (Purpose p : Roles.of(g))
		{
			if (p.role == role)
			{
				return true;
			}
		}
		return false;
	}

	/** Of two versions of one item: the one with a GE price (cheapest), else the one named like its page. */
	private GearItem preferred(GearItem a, GearItem b)
	{
		int pa = a.tradeable ? prices.buy(a.id) : 0, pb = b.tradeable ? prices.buy(b.id) : 0;
		if (pa > 0 && pb > 0)
		{
			return pb < pa ? b : a;
		}
		if (pa > 0 || pb > 0)
		{
			return pa > 0 ? a : b;
		}
		return !a.name.equals(a.page()) && b.name.equals(b.page()) ? b : a;
	}

	// ---- skilling --------------------------------------------------------------------------------------------------

	private void tools(Map<String, List<Upgrade>> out)
	{
		for (Ladder l : ds.ladders())
		{
			if (!l.key.startsWith("skill:"))
			{
				continue;
			}
			String skill = l.key.substring(6, l.key.indexOf('/'));
			int si = Skills.index(skill);
			// a tier is a level step: variants at one level (Dragon pickaxe, its (or) and (upgraded)) are one tier
			List<Integer> levels = new ArrayList<>();
			int ownedLevel = -1;
			String ownedPage = null;
			for (int i = 0; i < l.size(); i++)
			{
				GearItem g = en.itemOnPage(l.page(i));
				int lvl = g == null ? 0 : Math.max(1, g.requiredLevel(si));
				if (!levels.contains(lvl))
				{
					levels.add(lvl);
				}
				if (ownedPages.contains(l.page(i)) && lvl >= ownedLevel)
				{
					ownedLevel = lvl;
					ownedPage = l.page(i);
				}
			}
			// the upgrade worth naming is the best tool you can use: every version at that level competes on cost
			int topLevel = -1;
			List<GearItem> top = new ArrayList<>();
			for (int i = 0; i < l.size(); i++)
			{
				GearItem g = en.itemOnPage(l.page(i));
				if (g == null || !player.canWear(g) || !obtainable(g))
				{
					continue;
				}
				int lvl = Math.max(1, g.requiredLevel(si));
				if (lvl > topLevel)
				{
					topLevel = lvl;
					top.clear();
				}
				if (lvl == topLevel)
				{
					top.add(g);
				}
			}
			if (topLevel <= ownedLevel)
			{
				continue;
			}
			int steps = levels.indexOf(topLevel) - (ownedLevel < 0 ? -1 : levels.indexOf(ownedLevel));
			String from = ownedPage != null ? ownedPage + " → " : "";
			Upgrade best = null;
			for (GearItem g : top)
			{
				Upgrade u = cost(skill, g, steps, "+" + steps + (steps == 1 ? " tier" : " tiers") + " (" + from
					+ g.page() + ")");
				if (best == null || u.score > best.score)
				{
					best = u;
				}
			}
			out.computeIfAbsent(skill, k -> new ArrayList<>()).add(best);
		}
	}

	private void outfits(Map<String, List<Upgrade>> out)
	{
		Map<String, Set<String>> ownedSlots = new HashMap<>();   // skill → slots you have a piece for
		Map<String, Map<String, GearItem>> pieces = new HashMap<>();   // skill → slot → a piece to get
		for (int i = 0; i < ds.size(); i++)
		{
			GearItem g = ds.at(i);
			String slot = Purpose.ladderSlot(g);
			for (String t : g.tags)
			{
				if (!t.startsWith("xp:") || !OUTFIT_XP.containsKey(slot))
				{
					continue;
				}
				String skill = t.substring(3);
				if (ownedPages.contains(g.page()))
				{
					ownedSlots.computeIfAbsent(skill, k -> new HashSet<>()).add(slot);
				}
				else if (player.canWear(g) && obtainable(g))
				{
					pieces.computeIfAbsent(skill, k -> new HashMap<>()).merge(slot, g, this::preferred);
				}
			}
		}
		pieces.forEach((skill, bySlotPiece) ->
		{
			Set<String> have = ownedSlots.getOrDefault(skill, Collections.emptySet());
			bySlotPiece.forEach((slot, g) ->
			{
				if (have.contains(slot))
				{
					return;
				}
				boolean completes = have.size() == OUTFIT_XP.size() - 1;
				double xp = OUTFIT_XP.get(slot) + (completes ? OUTFIT_SET_XP : 0);
				out.computeIfAbsent(skill, k -> new ArrayList<>()).add(cost(skill, g, xp,
					String.format("+%.1f%% %s XP%s", xp, skill, completes ? " (completes the set)" : "")));
			});
		});
	}

	// ---- cost paths ------------------------------------------------------------------------------------------------

	/** A path's acquisition part: steps, gp paid (positive) and hours. */
	private static final class Path
	{
		final List<Step> steps;
		final long gp;
		final double hours;

		Path(List<Step> steps, long gp, double hours)
		{
			this.steps = steps;
			this.gp = gp;
			this.hours = hours;
		}
	}

	private Upgrade cost(String group, GearItem g, double gain, String gainLabel)
	{
		List<Step> steps = new ArrayList<>();
		questsFirst(g, steps);
		int qty = stackSize(g);
		Path get = iron ? fastest(g, 0, qty) : cheapest(g, qty);
		if (get == null)
		{
			Path effort = fastest(g, 0, qty);   // a main's untradeable unlock: show the effort
			if (effort != null)
			{
				steps.addAll(effort.steps);
				return new Upgrade(group, g, gain, gainLabel, steps, Long.MIN_VALUE, effort.hours,
					iron ? gain / (effort.hours + 0.05) : -1);
			}
			steps.add(new Step(Kind.NEED, g.name + ": " + describe(g), 0, 0));
			return new Upgrade(group, g, gain, gainLabel, steps, Long.MIN_VALUE, Double.NaN, -1);
		}
		long received = 0;
		for (Owned r : retired(g))
		{
			Step sale = disposal(r);
			received += sale.gp;
			steps.add(sale);
		}
		steps.addAll(get.steps);
		long net = get.gp - received;
		double score;
		if (iron)
		{
			score = gain / (get.hours + 0.05);
		}
		else
		{
			// free or profitable upgrades rank by gain first; a bigger profit only breaks ties (it adds under 1, while
			// gains apart by MIN_GAIN differ by 5000)
			score = net <= 0 ? gain * 1e6 + Math.min(-net, 1_000_000_000L) / 1e9 : gain / (net / 1e6);
		}
		return new Upgrade(group, g, gain, gainLabel, steps, iron && get.gp == 0 ? Long.MIN_VALUE : net,
			iron ? get.hours : (get.hours > 0 ? get.hours : Double.NaN), score);
	}

	/**
	 * Quests tied to the item that you haven't finished, as the path's first steps. The Wiki's list mixes quests needed
	 * to wear an item with ones needed to get it, so these read as a hint. None while your quests aren't known.
	 */
	private void questsFirst(GearItem g, List<Step> steps)
	{
		if (player.questsDone == null)
		{
			return;
		}
		for (String q : g.quests)
		{
			if (!player.questsDone.contains(q))
			{
				steps.add(new Step(Kind.QUEST, q + " (not done; may be needed)", 0, 0));
			}
		}
	}

	/**
	 * Ammunition and thrown weapons come in stacks: an upgrade replaces the stack you use, so it is priced for that many
	 * (the largest stack you own in the slot, or {@link #DEFAULT_STACK}). Everything else is one item.
	 */
	private int stackSize(GearItem g)
	{
		if (!stacks(g))
		{
			return 1;
		}
		long most = 0;
		for (Owned o : bySlot.getOrDefault(Purpose.ladderSlot(g), Collections.emptyList()))
		{
			if (stacks(o.item))
			{
				most = Math.max(most, o.quantity);
			}
		}
		return most > 0 ? (int) Math.min(most, 100_000) : DEFAULT_STACK;
	}

	static boolean stacks(GearItem g)
	{
		return g.slot == Slot.AMMO || "Thrown".equals(g.style);
	}

	private static String times(int qty, String name)
	{
		return qty > 1 ? qty + " × " + name : name;
	}

	/** Main: the cheapest of the GE, buying missing parts and making it, or a coin shop. Null when none has a price. */
	private Path cheapest(GearItem g, int qty)
	{
		Path best = null;
		int price = g.tradeable ? prices.buy(g.id) : 0;
		if (price > 0)
		{
			long gp = (long) price * qty;
			best = new Path(List.of(new Step(Kind.BUY, times(qty, g.name), -gp, 0)), gp, 0);
		}
		for (Source s : g.sources)
		{
			Path p = null;
			if (s.type == Source.Type.SHOP && coins(s) && s.price > 0)
			{
				long gp = (long) s.price * qty;
				p = new Path(List.of(new Step(Kind.SHOP, times(qty, g.name) + " (" + s.from + ")", -gp, 0)), gp, 0);
			}
			else if (s.type == Source.Type.MAKE && qty == 1 && skillsMet(s))
			{   // recipes for stacks make several at once and the Wiki rows don't say how many: price those on the GE
				p = makeFromParts(g, s);
			}
			if (p != null && (best == null || p.gp < best.gp))
			{
				best = p;
			}
		}
		return best;
	}

	/** Buy the parts you're missing on the GE and make it; null when a missing part has no price. */
	private Path makeFromParts(GearItem g, Source s)
	{
		List<Step> steps = new ArrayList<>();
		long gp = 0;
		List<String> have = new ArrayList<>();
		for (int i = 0; i < s.materials.length; i++)
		{
			if (owns(s, i))
			{
				have.add(s.materials[i]);
				continue;
			}
			int each = s.materialIds[i] > 0 ? prices.buy(s.materialIds[i]) : 0;
			if (each <= 0)
			{
				return null;
			}
			long cost = (long) each * s.quantities[i];
			gp += cost;
			steps.add(new Step(Kind.BUY, (s.quantities[i] > 1 ? s.quantities[i] + " × " : "") + s.materials[i], -cost, 0));
		}
		steps.add(new Step(Kind.MAKE, g.name + (have.isEmpty() ? "" : " from your " + String.join(", ", have)), 0, 0));
		return new Path(steps, gp, 0);
	}

	/**
	 * Ironman (and a main's untradeable unlock): the fastest known way. Drops cost expected kills × time per kill; coin
	 * shops cost coins and no time; recipes need parts you own or can get the same way (depth limits that to one
	 * level). Null when no way has a known effort.
	 */
	private Path fastest(GearItem g, int depth, int qty)
	{
		Path best = null;
		for (Source s : g.sources)
		{
			Path p = null;
			if (s.type == Source.Type.DROP && qty == 1)
			{   // a stack's drop gives an unknown number per kill: no honest effort to show
				p = drop(s);
			}
			else if (s.type == Source.Type.SHOP && coins(s) && s.price > 0)
			{
				long gp = (long) s.price * qty;
				p = new Path(List.of(new Step(Kind.SHOP, times(qty, g.name) + " (" + s.from + ")", -gp, 0)), gp, 0);
			}
			else if (s.type == Source.Type.MAKE && depth == 0 && qty == 1 && skillsMet(s))
			{
				p = makeWithEffort(g, s, depth);
			}
			if (p != null && (best == null || p.hours < best.hours || (p.hours == best.hours && p.gp < best.gp)))
			{
				best = p;
			}
		}
		return best;
	}

	private Path drop(Source s)
	{
		Monster m = s.from == null ? null : ds.monster(s.from);
		if (m == null || s.chance <= 0 || s.from.toLowerCase().contains("impling"))
		{
			return null;   // implings are caught, not killed: hitpoints say nothing about the effort
		}
		double dps = monsterDps(m);
		if (dps <= 0)
		{
			return null;
		}
		double kills = 1 / s.chance;
		double hours = kills * (m.hitpoints / dps + SECONDS_PER_KILL_EXTRA) / 3600;
		String what = s.from + " ×" + Math.round(kills) + " (1/" + Math.round(kills) + " drop)";
		return new Path(List.of(new Step(Kind.KILL, what, 0, hours)), 0, hours);
	}

	private Path makeWithEffort(GearItem g, Source s, int depth)
	{
		List<Step> steps = new ArrayList<>();
		long gp = 0;
		double hours = 0;
		for (int i = 0; i < s.materials.length; i++)
		{
			if (owns(s, i))
			{
				continue;
			}
			GearItem part = en.itemNamed(s.materials[i]);
			Path p = part == null ? null : fastest(part, depth + 1, 1);
			if (p == null)
			{
				return null;   // a part with no known way: the item can't be ranked by effort
			}
			steps.addAll(p.steps);
			gp += p.gp;
			hours += p.hours;
		}
		steps.add(new Step(Kind.MAKE, g.name, 0, 0));
		return new Path(steps, gp, hours);
	}

	/** Your best DPS against a monster with any style's best owned set. */
	private double monsterDps(Monster m)
	{
		return monsterDps.computeIfAbsent(m.name, k ->
		{
			double best = 0;
			for (Style s : Style.values())
			{
				best = Math.max(best, Dps.average(s, base.get(s), combat, List.of(m)));
			}
			return best;
		});
	}

	/** Owned items this upgrade would make redundant (that aren't redundant already). */
	private List<Owned> retired(GearItem g)
	{
		String slot = Purpose.ladderSlot(g);
		List<Owned> group = bySlot.getOrDefault(slot, Collections.emptyList());
		if (group.isEmpty())
		{
			return Collections.emptyList();
		}
		List<Owned> with = null;   // the slot with the upgrade added, built only when something could be retired
		Set<String> pages = null;
		List<Owned> out = new ArrayList<>();
		for (Owned a : group)
		{
			if (alreadyRedundant.contains(a.item.id) || keep.contains(a.item.name) || !en.couldRetire(g, a, player))
			{
				continue;
			}
			if (with == null)
			{
				with = new ArrayList<>(group);
				with.add(new Owned(g, 1, Roles.of(g), null));
				pages = new HashSet<>(ownedPages);
				pages.add(g.page());
			}
			Suggestion s = en.judge(a, with, player, pages);
			if (s != null && s.disposal != null)
			{
				out.add(a);
			}
		}
		return out;
	}

	/**
	 * How you'd get rid of what the upgrade retires, the whole stack: the GE after tax (taxed per item, as the GE does)
	 * or high alch when that pays more (mains), alch (ironmen).
	 */
	private Step disposal(Owned o)
	{
		GearItem r = o.item;
		int qty = (int) Math.min(Math.max(o.quantity, 1), Integer.MAX_VALUE);
		String name = times(qty, r.name);
		if (!iron && r.tradeable)
		{
			int sell = prices.sell(r.id);
			long net = sell - Prices.tax(sell);
			if (net > 0 && net >= r.alch)
			{
				return new Step(Kind.SELL, name + " (GE, after tax" + (prices.slowToSell(r.id, qty) ? ", slow to sell" : "")
					+ ")", net * qty, 0);
			}
		}
		if (r.alch > 0)
		{
			return new Step(Kind.ALCH, name, (long) r.alch * qty, 0);
		}
		return new Step(Kind.DROP, name + (r.tradeable ? "" : " (untradeable: drop or store)"), 0, 0);
	}

	private boolean owns(Source s, int i)
	{
		return (s.materialIds[i] > 0 && ownedIds.contains(s.materialIds[i])) || ownedNames.contains(s.materials[i]);
	}

	private static boolean coins(Source s)
	{
		return s.currency == null || s.currency.equalsIgnoreCase("Coins");
	}

	private boolean skillsMet(Source s)
	{
		for (int i = 0; i < s.skills.length; i++)
		{
			if (player.level(s.skills[i]) < s.levels[i])
			{
				return false;
			}
		}
		return true;
	}

	/** A one-line hint of how the item is obtained when no path has a cost: "Shop: Tokkul", "Drop: TzTok-Jad". */
	private static String describe(GearItem g)
	{
		for (Source s : g.sources)
		{
			switch (s.type)
			{
				case SHOP:
					return "from " + s.from + (s.price > 0 ? " for " + s.price + " " + s.currency : "");
				case DROP:
					return "dropped by " + s.from;
				default:
					List<String> needs = new ArrayList<>();
					for (int i = 0; i < s.materials.length; i++)
					{
						needs.add(s.materials[i]);
					}
					String skills = "";
					for (int i = 0; i < s.skills.length; i++)
					{
						skills += (skills.isEmpty() ? " (" : ", ") + Skills.NAMES[s.skills[i]] + " " + s.levels[i];
					}
					return "made from " + String.join(" + ", needs) + (skills.isEmpty() ? "" : skills + ")");
			}
		}
		return "no source on the Wiki";
	}

	/**
	 * Ranked upgrades first (best score), then a couple with no known cost (biggest gain). Items that do exactly the same
	 * (same slot, same gain: a trimmed amulet and the plain one) appear once, the best-scored.
	 */
	private List<Upgrade> rank(List<Upgrade> all)
	{
		List<Upgrade> ranked = new ArrayList<>(), unknown = new ArrayList<>();
		all.sort(Comparator.comparingDouble((Upgrade u) -> -u.score));
		Set<String> seen = new HashSet<>();
		for (Upgrade u : all)
		{
			if (u.score >= 0 && !limits.allows(u))
			{
				continue;   // over your budget or time limit
			}
			if (seen.add(u.target.slot + "|" + Math.round(u.gain * 1e6)))
			{
				(u.score >= 0 ? ranked : unknown).add(u);
			}
		}
		unknown.sort(Comparator.comparingDouble((Upgrade u) -> -u.gain));
		List<Upgrade> out = new ArrayList<>(ranked.subList(0, Math.min(SHOWN, ranked.size())));
		out.addAll(unknown.subList(0, Math.min(UNKNOWN_SHOWN, unknown.size())));
		return Collections.unmodifiableList(out);
	}
}
