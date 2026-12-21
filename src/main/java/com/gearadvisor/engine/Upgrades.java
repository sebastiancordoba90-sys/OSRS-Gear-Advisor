package com.gearadvisor.engine;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Ladder;
import com.gearadvisor.data.Monster;
import com.gearadvisor.data.Rec;
import com.gearadvisor.data.Skills;
import com.gearadvisor.data.Slot;
import com.gearadvisor.data.Source;
import com.gearadvisor.engine.Analysis.Owned;
import com.gearadvisor.engine.Analysis.Suggestion;
import com.gearadvisor.engine.Dps.Style;
import com.gearadvisor.engine.Upgrade.Kind;
import com.gearadvisor.engine.Upgrade.Step;
import java.util.ArrayList;
import java.util.Arrays;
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
 * Gear progression per combat style and per skill. For every slot, a track: the items above what you use there, each
 * doing more and costing more than the one before, so you can see how far ahead you can skip. Each rung says what it
 * replaces, what it costs, what you can sell from that slot to pay for it, and whether you can afford it. Picks rank by
 * "bang for buck":
 * gain per million gp for mains, gain per hour for ironmen.
 * <ul>
 * <li><b>Combat gain</b>: average DPS with the item in your best owned set for the style, against the monsters your
 * focus picks: one monster you searched for, else bosses, other monsters, or both (the general reference set).</li>
 * <li><b>A searched monster with Wiki tables</b>: only the styles and slots its Strategies page recommends, and in
 * each slot only the items it lists above the best one you own, ranked by its tiers.</li>
 * <li><b>Main cost</b>: the GE price when it can be bought, or a coin shop when that's cheaper; parts and making it only
 * when the item itself can't be bought.</li>
 * <li><b>Selling for a slot</b>: the items the upgrade replaces, and ones already unused in that slot (GE after tax;
 * untradeables that can be dismantled are, and their parts sold; else alched). Your keep-list is never sold.</li>
 * <li><b>Ironman cost</b>: the fastest drop (expected kills × time to kill with your best set + 5 s), coin shop or
 * recipe whose parts you own or can get the same way (one level deep).</li>
 * <li><b>Skilling</b>: tools by steps up their ladder; the standard XP outfits by XP % per piece.</li>
 * <li><b>Pick</b>: per track, the best bang for buck you can afford, else the cheapest rung. Overall ranks each group's
 * pick: affordable first, with tool tiers counted as 5% each and outfit XP as its percentage.</li>
 * </ul>
 */
final class Upgrades
{
	private static final int COSTED = Integer.MAX_VALUE;   // every candidate over MIN_GAIN gets a cost path: a cheap
	                                                     // small gain can be the best bang for buck
	private static final int RUNGS = 8;            // rungs shown per track: the next step up first
	private static final double TIER_WORTH = 0.05; // a tool tier, compared with combat gains in the Overall ranking
	private static final int UNKNOWN_SHOWN = 2;    // upgrades with no known cost kept per group, after the ranked ones
	private static final double MIN_GAIN = 0.005;  // ignore combat gains under 0.5%
	private static final double WIKI_TIER_WORTH = 0.05;   // a step up a Wiki table, in the Overall ranking
	private static final double SECONDS_PER_KILL_EXTRA = 5;   // respawn, looting, walking
	private static final Map<String, Double> OUTFIT_XP = Map.of("head", 0.4, "body", 0.8, "legs", 0.6, "feet", 0.2);
	private static final double OUTFIT_SET_XP = 0.5;
	private static final int DEFAULT_STACK = 500;  // stack size an ammo upgrade is priced for when you own none

	private final Engine en;
	private final Dataset ds;
	private final PlayerState player;
	private final Prices prices;
	private final Combat combat;
	/** The fight is against vampyres: their weapons (Blisterwood, Ivandis) are worth carrying. */
	private final boolean vampyres;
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
	private final Focus focus;
	private final long cash;

	Upgrades(Engine en, PlayerState player, Prices prices, Set<Integer> ownedIds, Map<String, List<Owned>> bySlot,
		Set<Integer> alreadyRedundant, Set<String> keep, Limits limits, Focus focus, long cash)
	{
		this.limits = limits;
		this.focus = focus;
		this.cash = cash;
		this.en = en;
		this.alreadyRedundant = alreadyRedundant;
		this.keep = keep;
		this.ds = en.dataset();
		this.player = player;
		this.prices = prices;
		this.combat = new Combat(player);
		Monster asked = focus.monster == null ? null : ds.monster(focus.monster);
		this.combat.onTask = focus.task && (asked == null || asked.task());   // no task can be the Corporeal Beast
		this.vampyres = asked != null ? asked.is("vampyre1") || asked.is("vampyre2") || asked.is("vampyre3")
			: focus.type != null && focus.type.startsWith("vampyre");
		this.combat.weapon = focus.weapon;
		this.iron = player.account.ironman();
		this.ownedIds = ownedIds;
		this.bySlot = bySlot;
		// per style, the owned items you can wear that do that style's job: a robe never joins the melee search
		Map<Style, List<GearItem>> wearable = new EnumMap<>(Style.class);
		for (Style s : Style.values())
		{
			wearable.put(s, new ArrayList<>());
		}
		List<GearItem> anyWearable = new ArrayList<>();   // for the Wiki's tables: a ring of suffering has no style
		for (List<Owned> l : bySlot.values())
		{
			for (Owned o : l)
			{
				ownedNames.add(o.item.name);
				ownedPages.add(o.item.page());
				if (!wearsHere(o.item))
				{
					continue;
				}
				anyWearable.add(o.item);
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
			Loadouts lo = new Loadouts(s, wearable.get(s), combat, monsters(s));
			loadouts.put(s, lo);
			GearItem[] set = lo.best();
			// of the searched monster's Wiki tables for the style ("Chinchompas", "Tbow / Bowfa"), the one whose
			// setup does most for you
			Rec rec = null;
			GearItem[] bestSet = set;
			double bestDps = Double.NEGATIVE_INFINITY;
			boolean bestFollows = false;
			Monster one = searched();
			for (Rec r : one == null ? Collections.<Rec>emptyList() : one.recs())
			{
				if (r.style.equals(s.key))
				{
					// void only where the table lists it: a table without it starts from your gear without void
					GearItem[] t = withWikiVoid(s, lo, wikiSet(s, lo, listsVoid(r) ? set : lo.withoutVoid(set), r,
						anyWearable), r);
					GearItem w = t[Slot.WEAPON.ordinal()];
					// a table whose weapon you have beats one you can't follow (its Chinchompas when you have none)
					boolean follows = !r.covers(Slot.WEAPON) || w != null && (r.tierOf(Slot.WEAPON, w.id) >= 0
						|| listedFamily(r, w));
					double d = lo.dps(t);
					if (follows && !bestFollows || follows == bestFollows && d > bestDps + 1e-9)
					{
						rec = r;
						bestSet = t;
						bestDps = d;
						bestFollows = follows;
					}
				}
			}
			if (bestDps <= 0 && lo.dps(set) > 0)
			{
				rec = null;   // no Wiki setup you can fight in: the DPS pick
				bestSet = set;
			}
			recOf.put(s, rec);
			set = lo.noPartialVoid(bestSet);
			base.put(s, set);
			baseDps.put(s, lo.dps(set));
		}
	}

	private static final String FAMILY = "~";

	private static final Slot[] VOID_SLOTS = {Slot.HEAD, Slot.BODY, Slot.LEGS, Slot.HANDS};

	/**
	 * The table's set with your whole void on instead, when the table lists void and ranks it at least as high in its
	 * four slots as what the set wears there (by DPS when even); the table's other slots stay. On a slayer task the
	 * slayer helmet keeps its place.
	 */
	private GearItem[] withWikiVoid(Style s, Loadouts lo, GearItem[] set, Rec r)
	{
		GearItem head = set[Slot.HEAD.ordinal()];
		if (!listsVoid(r) || combat.onTask && head != null && head.hasTag("slayer-task"))
		{
			return set;
		}
		set = lo.noPartialVoid(set);   // void pieces left from your general best set: the set without void
		GearItem[] v = lo.voided(set, false);
		if (v == null || lo.dps(v) <= 0)
		{
			return set;
		}
		int now = tierSum(lo, r, set), with = tierSum(lo, r, v);
		return with < now || with == now && lo.dps(v) > lo.dps(set) + 1e-9 ? v : set;
	}

	/**
	 * The set's Wiki tiers in the void slots added up. Gear the table doesn't name takes the tier it reaches by damage
	 * (Oathplate, newer than a table, ranks with its Torva; a Crystal helm where it lists only Masori, below them).
	 */
	private int tierSum(Loadouts lo, Rec r, GearItem[] set)
	{
		int sum = 0;
		for (Slot sl : VOID_SLOTS)
		{
			if (!r.covers(sl))
			{
				continue;
			}
			GearItem g = set[sl.ordinal()];
			int[][] tiers = r.tiers(sl);
			Integer t = g == null ? null : tierOf(tierMap(r, sl), g);
			if (g != null && t == null)
			{
				double d = lo.dps(set);
				for (int i = 0; i < tiers.length && t == null; i++)
				{
					GearItem first = tiers[i].length == 0 ? null : ds.get(tiers[i][0]);
					GearItem[] trial = first == null ? null : lo.with(set, first);
					if (trial != null && d >= lo.dps(trial) - 1e-9)
					{
						t = i;
					}
				}
			}
			sum += t != null ? t : tiers.length;
		}
		return sum;
	}

	/** A table slot's tiers by page, and by family under "~" (Avernic treads (max) for your treads). */
	private Map<String, Integer> tierMap(Rec rec, Slot slot)
	{
		Map<String, Integer> tierOf = new HashMap<>();
		int[][] tiers = rec.tiers(slot);
		for (int i = 0; i < tiers.length; i++)
		{
			for (int id : tiers[i])
			{
				GearItem g = ds.get(id);
				if (g != null)
				{
					tierOf.putIfAbsent(g.page(), i);
					tierOf.putIfAbsent(FAMILY + family(g.name), i);
				}
			}
		}
		return tierOf;
	}

	/** Whether the table lists a void piece in any slot. */
	private boolean listsVoid(Rec r)
	{
		for (Slot sl : new Slot[]{Slot.HEAD, Slot.BODY, Slot.LEGS, Slot.HANDS})
		{
			if (r.covers(sl))
			{
				for (int[] tier : r.tiers(sl))
				{
					for (int id : tier)
					{
						GearItem g = ds.get(id);
						if (g != null && Loadouts.loose(g))
						{
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	/** Which of the searched monster's Wiki tables the style's setup follows (its place in them), or -1. */
	int table(Style s)
	{
		Rec r = recOf.get(s);
		return r == null ? -1 : searched().recs().indexOf(r);
	}

	/** Whether the table names a copy of the weapon (your Bow of Faerdhinen (c) for its Bow of Faerdhinen). */
	private boolean listedFamily(Rec r, GearItem w)
	{
		for (int[] tier : r.tiers(Slot.WEAPON))
		{
			for (int id : tier)
			{
				GearItem g = ds.get(id);
				if (g != null && (g.page().equals(w.page()) || family(g.name).equals(family(w.name))))
				{
					return true;
				}
			}
		}
		return false;
	}

	/** An item's name without its trailing variants: "Ring of suffering (ri)" and "(i)" are both "Ring of suffering". */
	static String family(String name)
	{
		String n = name;
		while (n.endsWith(")") && n.lastIndexOf(" (") > 0)
		{
			n = n.substring(0, n.lastIndexOf(" ("));
		}
		return n;
	}

	private static Integer tierOf(Map<String, Integer> tierOf, GearItem g)
	{
		Integer t = tierOf.get(g.page());
		return t != null ? t : tierOf.get(FAMILY + family(g.name));
	}

	/**
	 * Whether a table's tiers for a slot fall in damage order (each tier's first item doing at least what the next
	 * tier's does, in your set): then it's a damage ranking, and gear it doesn't name can be judged on damage.
	 */
	private boolean byDamage(Style s, Loadouts lo, GearItem[] set, int[][] tiers)
	{
		double last = Double.POSITIVE_INFINITY;
		for (int[] tier : tiers)
		{
			GearItem g = tier.length == 0 ? null : ds.get(tier[0]);
			GearItem[] trial = g == null || s == Style.RANGED && !fits(set, g) ? null : lo.with(set, g);
			if (trial == null)
			{
				continue;
			}
			double d = lo.dps(trial);
			if (d > last + 1e-9)
			{
				return false;
			}
			last = d;
		}
		return true;
	}

	/**
	 * Your set as the Wiki would wear it against the searched monster: in each slot its table covers (weapon first),
	 * the owned item in its highest tier, DPS breaking ties within a tier; ammo only what the weapon fires. Slots the
	 * table doesn't cover keep the DPS pick.
	 */
	private GearItem[] wikiSet(Style s, Loadouts lo, GearItem[] set, Rec rec, List<GearItem> mine)
	{
		List<Slot> order = new ArrayList<>(Arrays.asList(Slot.values()));
		order.remove(Slot.WEAPON);
		order.add(0, Slot.WEAPON);
		for (Slot slot : order)
		{
			if (slot == Slot.TWO_HANDED || slot == Slot.OTHER || !rec.covers(slot))
			{
				continue;
			}
			// the Wiki lists Avernic treads (max) and Ring of suffering (ri): your plain treads and (i) ring are the
			// same item, so they take its tier
			Map<String, Integer> tierOf = tierMap(rec, slot);
			int[][] tiers = rec.tiers(slot);
			GearItem cur = set[slot.ordinal()];
			if (cur != null && combat.onTask && cur.hasTag("slayer-task"))
			{
				continue;   // the Wiki's tables assume you're off task: on task the slayer helmet stays
			}
			Integer curTier = cur == null ? null : tierOf(tierOf, cur);
			int best = curTier == null ? Integer.MAX_VALUE : curTier;
			// what you wear there that the table doesn't name (an anguish where it lists rupture, fury, glory) gives way
			// only to a listed item that does as much, when the table ranks the slot by damage; when it doesn't (Ring of
			// suffering over Venator at Kree'arra: staying alive first), the Wiki's order stands
			double unlisted = cur != null && curTier == null && byDamage(s, lo, set, tiers) ? lo.dps(set)
				: Double.NEGATIVE_INFINITY;
			GearItem[] pick = null;
			double pickDps = 0;
			for (GearItem g : mine)
			{
				Integer t = Loadouts.slotOf(g) != slot ? null : tierOf(tierOf, g);
				if (Loadouts.slotOf(g) != slot || t == null || t > best || g == cur || Loadouts.loose(g)
					|| s == Style.RANGED && !fits(set, g))
				{
					continue;
				}
				GearItem[] trial = lo.with(set, g);
				if (trial == null)
				{
					continue;
				}
				double d = lo.dps(trial);
				if (d <= 0 && lo.dps(set) > 0 || d < unlisted - 1e-9)
				{
					continue;   // never a pick that stops you fighting (Avernic treads on Hydra's floor without the diary)
				}
				if (t < best || pick != null && d > pickDps || pick == null && cur != null && d > lo.dps(set))
				{
					pick = trial;
					pickDps = d;
					best = t;
				}
			}
			if (pick != null)
			{
				set = pick;
			}
		}
		return set;
	}

	/**
	 * The monsters a style's DPS is averaged over: the one you searched for, else the bosses or other monsters your
	 * focus picks, else the general reference set; only monsters the style can hit (Zulrah is out of melee reach).
	 */
	private List<Monster> monsters(Style s)
	{
		int hit = hit(s);
		Monster one = focus.monster == null ? null : ds.monster(focus.monster);
		if (one != null)
		{
			return List.of(one);   // judged on it even when this style can't reach it: reaches() keeps it out
		}
		return monsters(ds, focus.target, focus.type, hit);
	}

	/**
	 * Bosses, other monsters or both (both with no type: the general reference set), of one type when given (any
	 * monster of that type, when the content lists have none), that the style can hit.
	 */
	static List<Monster> monsters(Dataset ds, Focus.Target t, String type, int hit)
	{
		List<Monster> out = new ArrayList<>();
		Iterable<Monster> pool = t == Focus.Target.ANY && type == null ? ds.referenceMonsters() : ds.focusMonsters();
		for (Monster m : pool)
		{
			if (m.hitBy(hit) && (t == Focus.Target.ANY || m.boss() == (t == Focus.Target.BOSSES))
				&& (type == null || m.is(type)))
			{
				out.add(m);
			}
		}
		if (out.isEmpty() && type != null)
		{
			for (String name : ds.monsterNames(t == Focus.Target.BOSSES))
			{
				Monster m = ds.monster(name);
				if (m.hitBy(hit) && m.is(type))
				{
					out.add(m);
				}
			}
		}
		return out.isEmpty() ? ds.referenceMonsters() : out;
	}

	/**
	 * Owned item id → why it's needed: it's in your best set for a style against some kind of fight (the general mix,
	 * bosses, other monsters, demons, dragons, undead, kalphites; on a slayer task too when you own a black mask or
	 * slayer helmet). Only the styles and slots of the doubtful items are searched (with weapon, shield and ammo
	 * together, since they decide each other), each context on at most {@link #CONTEXT_MONSTERS} of its monsters.
	 */
	static Map<Integer, String> bestSomewhere(Engine en, PlayerState player, Map<String, List<Owned>> bySlot,
		List<GearItem> doubtful)
	{
		Dataset ds = en.dataset();
		java.util.EnumSet<Slot> slots = java.util.EnumSet.noneOf(Slot.class);
		java.util.EnumSet<Style> styles = java.util.EnumSet.noneOf(Style.class);
		for (GearItem g : doubtful)
		{
			Slot sl = Loadouts.slotOf(g);
			slots.add(sl);
			if (sl == Slot.WEAPON || sl == Slot.SHIELD || sl == Slot.AMMO)
			{
				slots.add(Slot.WEAPON);
				slots.add(Slot.SHIELD);
				slots.add(Slot.AMMO);
			}
			for (Purpose p : Roles.of(g))
			{
				for (Style s : Style.values())
				{
					if (p.role == role(s))
					{
						styles.add(s);
					}
				}
			}
		}
		Map<Style, List<GearItem>> wearable = new EnumMap<>(Style.class);
		boolean helm = false;
		for (Style s : Style.values())
		{
			wearable.put(s, new ArrayList<>());
		}
		for (List<Owned> l : bySlot.values())
		{
			for (Owned o : l)
			{
				String n = o.item.name.toLowerCase();
				helm |= n.contains("slayer helmet") || n.startsWith("black mask");
				if (!player.canWear(o.item))
				{
					continue;
				}
				for (Style s : Style.values())
				{
					if (o.does(role(s)))
					{
						wearable.get(s).add(o.item);
					}
				}
			}
		}
		Set<GearItem> unsure = new HashSet<>(doubtful);
		for (List<GearItem> l : wearable.values())
		{   // ties go to the item listed first: one already beaten never wins a tie with what beats it
			l.sort(Comparator.comparing(unsure::contains));
		}
		Map<Integer, String> out = new HashMap<>();
		for (Style s : styles)
		{
			if (wearable.get(s).isEmpty())
			{
				continue;
			}
			Combat plain = new Combat(player);
			// one full search for the style; every context then only re-picks the doubtful slots from it
			GearItem[] base = new Loadouts(s, wearable.get(s), plain, sample(ds.referenceMonsters())).best();
			record(out, s, base, "monsters in general", false);
			for (Focus.Target t : new Focus.Target[]{Focus.Target.BOSSES, Focus.Target.OTHERS})
			{
				context(out, s, plain, wearable.get(s), base, slots, monsters(ds, t, null, hit(s)),
					t.label.toLowerCase(), false);
			}
			for (String[] type : Focus.TYPES)
			{
				context(out, s, plain, wearable.get(s), base, slots, monsters(ds, Focus.Target.ANY, type[0], hit(s)),
					type[1].toLowerCase(), false);
			}
			if (helm && slots.contains(Slot.HEAD))
			{   // a task only changes what the head slot is worth
				Combat task = new Combat(player);
				task.onTask = true;
				context(out, s, task, wearable.get(s), base, java.util.EnumSet.of(Slot.HEAD),
					ds.referenceMonsters(), "monsters in general", true);
			}
		}
		return out;
	}

	static final int CONTEXT_MONSTERS = 5;

	private static List<Monster> sample(List<Monster> all)
	{
		List<Monster> some = new ArrayList<>();
		int step = Math.max(1, all.size() / CONTEXT_MONSTERS);
		for (int i = 0; i < all.size() && some.size() < CONTEXT_MONSTERS; i += step)
		{
			some.add(all.get(i));
		}
		return some;
	}

	private static void context(Map<Integer, String> out, Style s, Combat c, List<GearItem> wearable, GearItem[] base,
		Set<Slot> slots, List<Monster> all, String against, boolean task)
	{
		record(out, s, new Loadouts(s, wearable, c, sample(all)).improve(base, slots), against, task);
	}

	private static void record(Map<Integer, String> out, Style s, GearItem[] set, String against, boolean task)
	{
		for (GearItem g : set)
		{
			if (g != null)
			{
				out.putIfAbsent(g.id, "Best " + s.key + " " + Loadouts.slotOf(g).label().toLowerCase() + " you own against "
					+ against + (task ? " on a slayer task" : ""));
			}
		}
	}

	private static int hit(Style s)
	{
		return s == Style.MELEE ? Monster.HIT_MELEE : s == Style.RANGED ? Monster.HIT_RANGED : Monster.HIT_MAGIC;
	}

	/** Whether the style can hit the monster you searched for (always, without one). */
	private boolean reaches(Style s)
	{
		Monster one = focus.monster == null ? null : ds.monster(focus.monster);
		return one == null || one.hitBy(hit(s)) || s == Style.MELEE && one.halberdReach();
	}

	/** Your best owned set per style and its average DPS over the monsters it's judged against. */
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
			GearItem bless = quivered(base.get(s)) ? ownedBlessing() : null;
			if (bless != null)
			{   // Dizana's quiver holds the arrows or bolts: the ammo slot takes a blessing too
				items.add(bless);
			}
			List<Analysis.Spec> specs = specs(s);
			GearItem spec = null;
			for (Analysis.Spec o : specs)
			{
				if (o.usable)
				{
					spec = o.item;
					break;
				}
			}
			out.add(new Analysis.Setup(label(s), reaches(s) ? baseDps.get(s) : 0, Collections.unmodifiableList(items),
				prayer, spec, specs));
		}
		return out;
	}

	static final int SPEC_IDEAS = 6;   // spec weapons to get, shown beside yours

	/**
	 * The special attack weapons for a style's setup, in the order to bring them: the searched monster's Wiki table's
	 * special row (best tier first) when it has one, else the spec weapons the Wiki's tables bring most for the style;
	 * then the other spec weapons you own. Each says what stops it (levels, quests, a monster it can't hurt, ammo it
	 * needs) or what it costs you (a two-hander takes your shield off for the spec).
	 */
	private List<Analysis.Spec> specs(Style s)
	{
		Map<String, GearItem> mine = new HashMap<>();   // page → your copy
		for (List<Owned> l : bySlot.values())
		{
			for (Owned o : l)
			{
				if (o.item.specEnergy > 0 && (o.item.slot == Slot.WEAPON || o.item.slot == Slot.TWO_HANDED))
				{
					mine.putIfAbsent(o.item.page(), o.item);
				}
			}
		}
		Rec r = rec(s);
		Monster one = searched();
		// the special rows of the monster's tables: the one your setup follows first, then its other tables of the
		// style (Kree'arra's Chinchompas table has none; its Tbow / Bowfa one brings a Zaryte crossbow or blowpipe)
		Map<Integer, Integer> tierOf = new LinkedHashMap<>();
		List<Rec> tables = new ArrayList<>();
		if (r != null)
		{
			tables.add(r);
		}
		if (one != null)
		{
			for (Rec x : one.recs())
			{
				if (x != r && x.style.equals(s.key))
				{
					tables.add(x);
				}
			}
		}
		for (Rec x : tables)
		{
			int[][] t = x.special();
			for (int i = 0; i < t.length; i++)
			{
				for (int id : t[i])
				{
					tierOf.merge(id, i, Math::min);
				}
			}
		}
		boolean wikiNames = !tierOf.isEmpty();
		List<GearItem> order = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		int ideas = 0;
		List<Integer> named = new ArrayList<>(tierOf.keySet());
		named.sort(Comparator.comparingInt(tierOf::get));
		for (int id : tierOf.isEmpty() ? ds.popularSpecs(s.key) : named)
		{
			GearItem g = ds.get(id);
			if (g == null || g.specEnergy <= 0 || !seen.add(g.page()))
			{
				continue;
			}
			GearItem have = mine.get(g.page());
			if (have == null && (ideas >= SPEC_IDEAS || !obtainable(g) || en.cosmetic(g)))
			{
				continue;
			}
			ideas += have == null ? 1 : 0;
			order.add(have != null ? have : g);
		}
		for (GearItem g : mine.values())
		{
			if (seen.add(g.page()) && weaponStyle(g) == s)
			{
				order.add(g);   // yours, though the Wiki doesn't bring it here
			}
		}
		List<Analysis.Spec> out = new ArrayList<>();
		for (GearItem g : order)
		{
			boolean own = mine.containsKey(g.page());
			List<String> notes = new ArrayList<>();
			String needs = needs(g);
			if (needs != null)
			{
				notes.add("Needs " + needs);
			}
			boolean hurts = true;
			Style ws = weaponStyle(g);
			Loadouts lo = loadouts.get(ws);
			GearItem[] trial = lo == null ? null : lo.with(base.get(ws), g);
			if (trial != null && lo.dps(trial) <= 0)
			{
				hurts = false;
				notes.add(ws == Style.RANGED && Dps.needsAmmo(g) && trial[Slot.AMMO.ordinal()] == null
					? "Needs ammo it fires" : "Can't hurt " + (one != null ? one.name : "these monsters"));
			}
			GearItem shield = base.get(s)[Slot.SHIELD.ordinal()];
			if (g.slot == Slot.TWO_HANDED && shield != null)
			{
				notes.add("Two-handed: your " + shield.name + " comes off for it");
			}
			Integer tier = null;
			for (Map.Entry<Integer, Integer> e : tierOf.entrySet())
			{
				GearItem t = ds.get(e.getKey());
				if (t != null && t.page().equals(g.page()))
				{
					tier = e.getValue();
					break;
				}
			}
			long price = own || !g.tradeable ? 0 : Math.max(0, prices.buy(g.id));
			if (own && Engine.worn(g))
			{
				notes.add("Uncharged: charge it first");
			}
			// with the Wiki naming specs for this fight, only those are brought (no Scorching bow at Kree'arra)
			boolean fits = !wikiNames || tier != null;
			if (own && !fits)
			{
				notes.add("Not one the Wiki brings here");
			}
			out.add(new Analysis.Spec(g, own, tier == null ? -1 : tier, notes.isEmpty() ? null : String.join(". ", notes),
				own && needs == null && hurts && fits, price));
		}
		return out;
	}

	/** The style a weapon fights with: a bow or crossbow ranged, a staff or sceptre magic, the rest melee. */
	private static Style weaponStyle(GearItem g)
	{
		if (Roles.isRangedWeapon(g))
		{
			return Style.RANGED;
		}
		boolean melee = false, magic = false;
		for (Purpose p : Roles.of(g))
		{
			melee |= p.role == Purpose.Role.MELEE;
			magic |= p.role == Purpose.Role.MAGIC;
		}
		return magic && !melee ? Style.MAGIC : Style.MELEE;
	}

	/** What you still need to use an item (levels, quests, a diary), or null when nothing. */
	private String needs(GearItem g)
	{
		StringBuilder needs = new StringBuilder();
		for (int i = 0; i < g.reqSkills.length; i++)
		{
			if (player.level(g.reqSkills[i]) < g.reqLevels[i])
			{
				needs.append(needs.length() == 0 ? "" : ", ").append(g.reqLevels[i]).append(' ')
					.append(Skills.NAMES[g.reqSkills[i]]);
			}
		}
		if (player.questsDone != null)
		{
			for (String q : g.quests)
			{
				if (!player.questsDone.contains(q))
				{
					needs.append(needs.length() == 0 ? "" : ", ").append(q);
				}
			}
		}
		if (!player.diaryDone(g))
		{
			needs.append(needs.length() == 0 ? "" : ", ").append(g.diary()).append(" diary");
		}
		return needs.length() == 0 ? null : needs.toString();
	}

	/** Tracks per group, each group's picks (and a couple of unknown-cost ideas), and the overall order. */
	static final class Result
	{
		final Map<String, List<Upgrade>> upgrades = new LinkedHashMap<>();
		final Map<String, List<Analysis.Track>> tracks = new LinkedHashMap<>();
		final List<Upgrade> overall = new ArrayList<>();
	}

	Result run()
	{
		Map<String, List<Upgrade>> groups = new LinkedHashMap<>();
		for (Style s : Style.values())
		{
			groups.put(label(s), reaches(s) ? combat(s) : Collections.emptyList());
		}
		Map<String, List<Upgrade>> skills = new TreeMap<>();
		tools(skills);
		outfits(skills);
		Activity act = focus.skill == null || focus.activity == null ? null : Activity.find(focus.skill, focus.activity);
		if (act != null && skills.containsKey(act.skill))
		{
			List<Upgrade> kept = new ArrayList<>();
			for (Upgrade u : skills.get(act.skill))
			{
				if (act.uses(u.slot))
				{
					kept.add(u);
				}
			}
			skills.put(act.skill, kept);
		}
		groups.putAll(skills);
		Result r = new Result();
		groups.forEach((group, all) ->
		{
			List<Upgrade> unknown = new ArrayList<>();
			List<Analysis.Track> tracks = tracks(group, all, unknown);
			List<Upgrade> picks = new ArrayList<>();
			for (Analysis.Track t : tracks)
			{
				picks.add(t.pick);
			}
			if (!tracks.isEmpty() && (combatGroup(group) || trained(group)))
			{   // a skill you own no tool or outfit piece for is probably not one you train: Skilling still lists it
				r.overall.add(tracks.get(0).pick);
			}
			unknown.sort(Comparator.comparingDouble((Upgrade u) -> -u.gain));
			Set<String> seen = new HashSet<>();
			int extra = 0;
			for (Upgrade u : unknown)
			{
				if (extra < UNKNOWN_SHOWN && seen.add(u.slot + "|" + Math.round(u.gain * 1e6)))
				{
					picks.add(u);
					extra++;
				}
			}
			r.tracks.put(group, Collections.unmodifiableList(tracks));
			r.upgrades.put(group, Collections.unmodifiableList(picks));
		});
		r.overall.sort(BEST);
		return r;
	}

	private static boolean combatGroup(String group)
	{
		return group.equals("Melee") || group.equals("Ranged") || group.equals("Magic");
	}

	/** Whether you own a tool or outfit piece for this skill. */
	private boolean trained(String skill)
	{
		for (List<Owned> l : bySlot.values())
		{
			for (Owned o : l)
			{
				for (Purpose p : o.purposes)
				{
					if ((p.role == Purpose.Role.TOOL || p.role == Purpose.Role.OUTFIT) && skill.equals(p.detail))
					{
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Affordable first, then bang for buck. */
	private static final Comparator<Upgrade> BEST = Comparator
		.comparing((Upgrade u) -> u.afford == Upgrade.Afford.SHORT)
		.thenComparingDouble(u -> -u.score);

	/**
	 * One track per slot: rungs with a known cost, each kept only when it does more than every cheaper one (so the list
	 * climbs), within your budget or time limit. The pick is the best scored rung you can afford, else the cheapest.
	 * Upgrades with no known cost go to unknown.
	 */
	private List<Analysis.Track> tracks(String group, List<Upgrade> all, List<Upgrade> unknown)
	{
		Map<String, List<Upgrade>> bySlotName = new LinkedHashMap<>();
		for (Upgrade u : all)
		{
			if (u.score < 0)
			{
				unknown.add(u);
			}
			else if (limits.allows(u))
			{
				bySlotName.computeIfAbsent(u.slot, k -> new ArrayList<>()).add(u);
			}
		}
		List<Analysis.Track> out = new ArrayList<>();
		bySlotName.forEach((slot, list) ->
		{
			list.sort(Comparator.comparingDouble((Upgrade u) -> iron ? u.hours : u.netGp)
				.thenComparingDouble(u -> -u.gain));
			List<Upgrade> rungs = new ArrayList<>();
			double top = Double.NEGATIVE_INFINITY;
			for (Upgrade u : list)
			{
				if (u.gain > top + 1e-9)
				{
					rungs.add(u);
					top = u.gain;
				}
			}
			Upgrade pick = null;
			for (Upgrade u : rungs)
			{
				if (u.afford != Upgrade.Afford.SHORT && (pick == null || u.score > pick.score))
				{
					pick = u;
				}
			}
			if (pick == null)
			{
				pick = rungs.get(0);
			}
			List<Upgrade> shown = new ArrayList<>(rungs.subList(0, Math.min(rungs.size(), RUNGS)));
			if (!shown.contains(pick))
			{
				shown.add(pick);
			}
			out.add(new Analysis.Track(group, slot, pick.from, Collections.unmodifiableList(shown), pick));
		});
		out.sort((a, b) -> BEST.compare(a.pick, b.pick));
		return out;
	}

	private static String label(Style s)
	{
		return Character.toUpperCase(s.key.charAt(0)) + s.key.substring(1);
	}

	// ---- combat ----------------------------------------------------------------------------------------------------

	private Monster searched()
	{
		return focus.monster == null ? null : ds.monster(focus.monster);
	}

	/** The searched monster's first Wiki table for this style (page order), or null. */
	/** The searched monster's Wiki table for the style that your setup follows (see the constructor), or null. */
	private Rec rec(Style s)
	{
		return recOf.get(s);
	}

	private final Map<Style, Rec> recOf = new EnumMap<>(Style.class);

	/** The Wiki's tables for the searched monster, by style, in page order: what the panel says it's fought with. */
	List<String> wikiStyles()
	{
		Monster one = searched();
		List<String> out = new ArrayList<>();
		if (one != null)
		{
			for (Rec r : one.recs())
			{
				String l = r.toString();
				if (!out.contains(l))
				{
					out.add(l);
				}
			}
		}
		return out;
	}

	private List<Upgrade> combat(Style s)
	{
		Rec rec = rec(s);
		Monster one = searched();
		if (rec != null)
		{
			return byWiki(s, rec, one.name);
		}
		if (one != null && !one.recs().isEmpty())
		{
			return Collections.emptyList();   // its Strategies page doesn't fight it this way
		}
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
			Upgrade u = cost(label(s), Loadouts.slotOf(g).label(), replaced(set, lo.with(set, g)), g, gain,
				String.format("+%.1f%% %s DPS", gain * 100, s.key), gain);
			u.dps = gain;
			out.add(u);
		}
		boolean quivered = quivered(set);
		if (set[Slot.AMMO.ordinal()] == null || quivered && ownedBlessing() == null)
		{   // melee, magic, ammo-free bows and Dizana's quiver leave the ammo slot free: a blessing's prayer is free
			GearItem bless = null;
			for (GearItem g : family.values())
			{
				if (Loadouts.blessing(g)
					&& (bless == null || (rada(g) != rada(bless) ? rada(g) : g.prayer > bless.prayer)))
				{
					bless = g;
				}
			}
			if (bless != null)
			{
				Upgrade u = cost(label(s), Slot.AMMO.label(), Collections.emptyList(), bless, MIN_GAIN,
					"+" + bless.prayer + " prayer in the ammo slot " + (quivered ? "your quiver frees" : "you leave empty"),
					MIN_GAIN);
				u.dps = 0;
				out.add(u);
			}
		}
		return out;
	}

	/**
	 * The Wiki table's slots: in each, the items it lists in tiers above the best one you own (and can wear), the
	 * better tier ranking higher; DPS is shown when the model sees a gain. When what you wear there isn't in the table,
	 * its top tier, and lower ones only when they do more. Ammo your weapon can't fire is skipped.
	 */
	private List<Upgrade> byWiki(Style s, Rec rec, String monster)
	{
		Loadouts lo = loadouts.get(s);
		GearItem[] set = base.get(s);
		double before = baseDps.get(s);
		List<Upgrade> out = new ArrayList<>();
		for (Slot slot : Slot.values())
		{
			if (slot == Slot.TWO_HANDED || slot == Slot.OTHER || !rec.covers(slot))
			{
				continue;
			}
			int[][] tiers = rec.tiers(slot);
			Map<String, Integer> tierOfPage = new HashMap<>();
			for (int i = 0; i < tiers.length; i++)
			{
				for (int id : tiers[i])
				{
					GearItem g = ds.get(id);
					if (g != null)
					{
						tierOfPage.putIfAbsent(g.page(), i);
					}
				}
			}
			int yours = tiers.length;
			for (List<Owned> l : bySlot.values())
			{
				for (Owned o : l)
				{
					Integer t = tierOfPage.get(o.item.page());
					if (t != null && t < yours && wearsHere(o.item))
					{
						yours = t;
					}
				}
			}
			Map<String, Object[]> best = new HashMap<>();   // page → {item, tier}
			for (int i = 0; i < yours; i++)
			{
				for (int id : tiers[i])
				{
					GearItem g = en.obtainableCopy(ds.get(id));
					if (g == null || ownedPages.contains(g.page()) || !wearsHere(g)
						|| en.cosmetic(g))
					{
						continue;
					}
					Object[] had = best.get(g.page());
					if (had == null)
					{
						best.put(g.page(), new Object[]{g, i});
					}
					else if ((int) had[1] == i)
					{
						had[0] = preferred((GearItem) had[0], g);
					}
				}
			}
			for (Object[] e : best.values())
			{
				GearItem g = (GearItem) e[0];
				int tier = (int) e[1];
				GearItem[] trial = lo.with(set, g);
				if (trial == null)
				{
					continue;
				}
				if (s == Style.RANGED && !fits(trial, g))
				{
					continue;   // the Wiki's bolts for someone whose crossbow can't fire them
				}
				double after = lo.dps(trial);
				double dps = (after - before) / Math.max(before, 0.5);
				if (yours == tiers.length && tier > 0 && dps <= MIN_GAIN
					&& set[slot.ordinal()] != null)
				{
					continue;   // what you wear there isn't in the table: a lower tier only when it does more
				}
				int steps = yours - tier;
				String label = (tier == 0 ? "Wiki's best" : "Wiki tier " + (tier + 1) + " of " + tiers.length)
					+ " vs " + monster + (dps > MIN_GAIN ? String.format(", +%.1f%% %s DPS", dps * 100, s.key) : "");
				Upgrade u = cost(label(s), Loadouts.slotOf(g).label(), replaced(set, trial), g, steps + Math.max(0, dps),
					label, steps * WIKI_TIER_WORTH + Math.max(0, dps));
				u.dps = Math.max(0, dps);
				out.add(u);
			}
		}
		return out;
	}

	/**
	 * Whether ranged ammo (arrows, bolts, javelins, tar: anything with ranged bonuses) is what the set's weapon fires;
	 * blessings and other ammo-slot items always fit.
	 */
	private static boolean rada(GearItem g)
	{
		return g.name.startsWith("Rada's");
	}

	/** Whether Dizana's quiver holds the set's arrows or bolts, which frees the ammo slot for a blessing. */
	static boolean quivered(GearItem[] set)
	{
		GearItem cape = set[Slot.CAPE.ordinal()], ammo = set[Slot.AMMO.ordinal()];
		return cape != null && cape.name.startsWith("Dizana's quiver") && ammo != null && !Loadouts.blessing(ammo);
	}

	/** Your best blessing to wear here: Rada's first, then the most prayer; null when you have none. */
	private GearItem ownedBlessing()
	{
		GearItem best = null;
		for (List<Owned> l : bySlot.values())
		{
			for (Owned o : l)
			{
				GearItem g = o.item;
				if (Loadouts.blessing(g) && wearsHere(g)
					&& (best == null || (rada(g) != rada(best) ? rada(g) : g.prayer > best.prayer)))
				{
					best = g;
				}
			}
		}
		return best;
	}

	static boolean fits(GearItem[] set, GearItem g)
	{
		if (Loadouts.slotOf(g) != Slot.AMMO)
		{
			return true;
		}
		GearItem weapon = set[Slot.WEAPON.ordinal()];
		boolean ranged = Engine.projectile(g) || g.rstr != 0 || g.atk[GearItem.RANGED] > 0;
		GearItem cape = set[Slot.CAPE.ordinal()];
		boolean quiver = cape != null && cape.name.startsWith("Dizana's quiver");
		// a blessing never displaces bolts, unless Dizana's quiver holds them and frees the ammo slot
		return ranged ? Dps.firesAmmo(weapon, g) : quiver || !Dps.needsAmmo(weapon);
	}

	/** What the trial set no longer wears from the set: the weapon and shield a two-hander replaces, the old ammo. */
	private static List<GearItem> replaced(GearItem[] set, GearItem[] trial)
	{
		List<GearItem> out = new ArrayList<>(2);
		List<GearItem> now = Arrays.asList(trial);
		for (GearItem g : set)
		{
			if (g != null && !now.contains(g))
			{
				out.add(g);
			}
		}
		return Collections.unmodifiableList(out);
	}

	/** Items you don't own, can wear now and that do this style's job; one per Wiki page (the cheapest to buy). */
	private Map<String, GearItem> candidates(Style s)
	{
		Purpose.Role role = role(s);
		Map<String, GearItem> family = new HashMap<>();
		for (int i = 0; i < ds.size(); i++)
		{
			GearItem g = ds.at(i);
			if (g.slot == Slot.OTHER || ownedPages.contains(g.page()) || !wearsHere(g) || !hasRole(g, role)
				|| !obtainable(g) || en.cosmetic(g))
			{
				continue;
			}
			family.merge(g.page(), g, this::preferred);
		}
		return family;
	}

	/** Whether you'd wear it in this fight: Blisterwood and Ivandis gear is for vampyres only. */
	private boolean wearsHere(GearItem g)
	{
		return player.canWear(g) && (vampyres || !g.hasTag("target:vampyres"));
	}

	private boolean obtainable(GearItem g)
	{
		return en.obtainable(g);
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

	// ---- trying gear on --------------------------------------------------------------------------------------------

	/**
	 * The setup as a slot-indexed set (a two-hander in WEAPON). Beside quivered arrows or bolts the setup also lists a
	 * blessing; the set keeps the projectile, as only it changes DPS.
	 */
	private static GearItem[] asSet(List<GearItem> items)
	{
		GearItem[] set = new GearItem[Slot.values().length];
		for (GearItem g : items)
		{
			int i = Loadouts.slotOf(g).ordinal();
			if (set[i] == null || !(Loadouts.blessing(g) && !Loadouts.blessing(set[i])))
			{
				set[i] = g;
			}
		}
		return set;
	}

	/** The blessing worn beside quivered arrows or bolts in the setup, or null. */
	private static GearItem besideQuiver(List<GearItem> setup)
	{
		if (quivered(asSet(setup)))
		{
			for (GearItem g : setup)
			{
				if (Loadouts.blessing(g))
				{
					return g;
				}
			}
		}
		return null;
	}

	private static List<GearItem> plus(List<GearItem> items, GearItem g)
	{
		List<GearItem> out = new ArrayList<>(items);
		out.add(g);
		return Collections.unmodifiableList(out);
	}

	private static List<GearItem> asList(GearItem[] set)
	{
		List<GearItem> out = new ArrayList<>();
		for (GearItem g : set)
		{
			if (g != null)
			{
				out.add(g);
			}
		}
		return Collections.unmodifiableList(out);
	}

	/**
	 * The setup with g put on: a two-hander takes the shield off, a one-hander after a two-hander gets your best shield
	 * back, a ranged weapon your best ammo for it. Null when it can't go on (a shield beside a two-hander).
	 */
	List<GearItem> tryOn(Style s, List<GearItem> setup, GearItem g)
	{
		GearItem[] now = asSet(setup);
		if (Loadouts.blessing(g) && quivered(now))
		{   // the quiver keeps the arrows or bolts: the blessing goes in the ammo slot beside them
			return plus(asList(now), g);
		}
		GearItem[] set = loadouts.get(s).with(now, g);
		if (set == null)
		{
			return null;
		}
		GearItem bless = besideQuiver(setup);
		if (bless == null && !quivered(now))
		{
			bless = ownedBlessing();   // the quiver just went on: your blessing joins it
		}
		return bless != null && quivered(set) ? plus(asList(set), bless) : asList(set);
	}

	/** The setup's DPS for the style against what the style is judged on; 0 when the style can't reach it. */
	double dpsOf(Style s, List<GearItem> setup)
	{
		return reaches(s) ? loadouts.get(s).dps(asSet(setup)) : 0;
	}

	// ---- progression tree ------------------------------------------------------------------------------------------

	private static final int TREE_ALTERNATIVES = 4;   // items shown per step besides the ones you own
	private static final int TREE_EARLIER = 2;        // steps kept below the one you're on
	private static final int TREE_BANDS = 10;         // about this many steps from an empty slot to the best

	/**
	 * The slot's whole progression for a style. With a searched monster whose Wiki table covers the slot: that table's
	 * tiers. Otherwise every item that does the style's job there (that you own, or that can be got), banded by the DPS
	 * it gives in your best set against the monsters you're judged on; by its bonuses for the style when nothing there
	 * changes DPS. Projectiles your weapon can't fire, ornaments and damaged copies are left out.
	 */
	Progression progression(Style s, Slot slot)
	{
		Loadouts lo = loadouts.get(s);
		GearItem[] set = base.get(s);
		GearItem worn = set[slot.ordinal()];
		GearItem weapon = set[Slot.WEAPON.ordinal()];
		Rec rec = rec(s);
		Monster one = searched();
		String against = one != null ? one.name : focus.type != null ? focus.type + "s"
			: focus.target == Focus.Target.BOSSES ? "bosses" : focus.target == Focus.Target.OTHERS ? "monsters"
			: "the reference monsters";
		if (slot == Slot.SHIELD && weapon != null && weapon.slot == Slot.TWO_HANDED)
		{
			return new Progression(label(s), slot.label(), "DPS vs " + against, Collections.emptyList(), -1, 0,
				"Your " + weapon.name + " is two-handed: no shield goes with it.");
		}
		if (rec != null && rec.covers(slot))
		{
			return wikiTree(s, slot, rec, one.name);
		}
		Purpose.Role role = role(s);
		Map<String, GearItem> byPage = new LinkedHashMap<>();
		for (int i = 0; i < ds.size(); i++)
		{
			GearItem g = ds.at(i);
			if (Loadouts.slotOf(g) != slot || !hasRole(g, role) || en.cosmetic(g)
				|| s == Style.RANGED && !fits(set, g))
			{
				continue;
			}
			boolean own = ownedIds.contains(g.id);
			if (g != worn && (Engine.worn(g) ? !obtainable(g) : !own && !obtainable(g)))
			{
				continue;   // a damaged copy only when it's the one you can get (an uncharged Eye of Ayak)
			}
			byPage.merge(g.page(), g, (a, b) -> a == worn || ownedIds.contains(a.id) ? a
				: b == worn || ownedIds.contains(b.id) ? b : preferred(a, b));
		}
		if (worn != null)
		{
			byPage.put(worn.page(), worn);
		}
		GearItem[] bare = set.clone();
		bare[slot.ordinal()] = null;
		double now = baseDps.get(s), empty = lo.dps(bare);
		List<Object[]> scored = new ArrayList<>();   // {item, dps, styleScore}
		double topDps = empty, topScore = 0;
		for (GearItem g : byPage.values())
		{
			GearItem[] trial = g == worn ? set : lo.with(set, g);
			if (trial == null)
			{
				continue;
			}
			double d = lo.dps(trial), sc = Math.max(0, Roles.styleScore(g, s.key));
			if (d < empty - 1e-9 && !ownedIds.contains(g.id) && g != worn)
			{
				continue;   // worse than leaving the slot empty
			}
			scored.add(new Object[]{g, d, sc});
			topDps = Math.max(topDps, d);
			topScore = Math.max(topScore, sc);
		}
		boolean byDps = (topDps - empty) / Math.max(empty, 0.5) > 0.004;
		double top = byDps ? topDps - empty : topScore;
		scored.sort(Comparator.comparingDouble((Object[] o) -> byDps ? (double) o[1] : (double) o[2])
			.thenComparingDouble(o -> (double) o[2]));
		double band = Math.max(top / TREE_BANDS, 1e-9);
		List<List<Object[]>> bands = new ArrayList<>();
		double start = Double.NEGATIVE_INFINITY;
		for (Object[] o : scored)
		{
			double v = byDps ? (double) o[1] - empty : (double) o[2];
			if (bands.isEmpty() || v > start + band)
			{
				bands.add(new ArrayList<>());
				start = v;
			}
			bands.get(bands.size() - 1).add(o);
		}
		int here = -1;
		for (int i = 0; i < bands.size() && worn != null; i++)
		{
			for (Object[] o : bands.get(i))
			{
				if (o[0] == worn)
				{
					here = i;
				}
			}
		}
		int first = here < 0 ? 0 : Math.max(0, here - TREE_EARLIER);
		List<Progression.Step> steps = new ArrayList<>();
		for (int i = first; i < bands.size(); i++)
		{
			List<Object[]> b = bands.get(i);
			b.sort(Comparator.comparingDouble((Object[] o) -> byDps ? -(double) o[1] : -(double) o[2])
				.thenComparingDouble(o -> -(double) o[2]));
			List<Progression.Node> nodes = new ArrayList<>();
			int more = 0, others = 0;
			for (Object[] o : b)
			{
				GearItem g = (GearItem) o[0];
				boolean own = ownedIds.contains(g.id) || ownedPages.contains(g.page());
				if (!own && others >= TREE_ALTERNATIVES)
				{
					more++;
					continue;
				}
				others += own ? 0 : 1;
				nodes.add(node(g, own, g == worn, ((double) o[1] - now) / Math.max(now, 0.5)));
			}
			double low = ((double) b.get(b.size() - 1)[1] - now) / Math.max(now, 0.5);
			double high = ((double) b.get(0)[1] - now) / Math.max(now, 0.5);
			boolean last = i == bands.size() - 1;
			String label = (last ? "Best in slot" : "Step " + (i + 1)) + (byDps ? gainRange(low, high) : "");
			steps.add(new Progression.Step(label, Collections.unmodifiableList(nodes), more));
		}
		String note = byDps ? null : "Nothing here changes your " + s.key + " DPS against " + against
			+ ": ranked by the slot's " + s.key + " bonuses, defence and prayer.";
		return new Progression(label(s), slot.label(), "DPS vs " + against, Collections.unmodifiableList(steps),
			here < 0 ? -1 : here - first, first, note);
	}

	/** " · +3% to +5% DPS", " · as now". */
	private static String gainRange(double lo, double hi)
	{
		if (Math.abs(hi) < 0.005 && Math.abs(lo) < 0.005)
		{
			return " · as now";
		}
		String a = pct(lo), b = pct(hi);
		return " · " + (a.equals(b) ? b : a + " to " + b) + " DPS";
	}

	private static String pct(double f)
	{
		return String.format("%+.0f%%", f * 100);
	}

	/** The searched monster's Wiki table for a slot as a tree: its tiers, weakest first. */
	private Progression wikiTree(Style s, Slot slot, Rec rec, String monster)
	{
		Loadouts lo = loadouts.get(s);
		GearItem[] set = base.get(s);
		GearItem worn = set[slot.ordinal()];
		double now = baseDps.get(s);
		int[][] tiers = rec.tiers(slot);
		List<Progression.Step> steps = new ArrayList<>();
		int here = -1;
		boolean skipped = false;
		for (int i = tiers.length - 1; i >= 0; i--)
		{
			Map<String, GearItem> byPage = new LinkedHashMap<>();
			for (int id : tiers[i])
			{
				GearItem g = ds.get(id);
				if (g == null || en.cosmetic(g))
				{
					continue;
				}
				if (!ownedPages.contains(g.page()))
				{
					g = en.obtainableCopy(g);
					if (g == null)
					{
						continue;
					}
				}
				if (s == Style.RANGED && !fits(set, g))
				{
					skipped = true;
					continue;
				}
				byPage.merge(g.page(), g, (a, b) -> ownedIds.contains(a.id) ? a : ownedIds.contains(b.id) ? b
					: preferred(a, b));
			}
			List<Progression.Node> nodes = new ArrayList<>();
			for (GearItem g : byPage.values())
			{
				boolean own = ownedPages.contains(g.page());
				boolean isWorn = worn != null && worn.page().equals(g.page());
				GearItem[] trial = isWorn ? set : lo.with(set, g);
				double gain = trial == null ? Double.NaN : (lo.dps(trial) - now) / Math.max(now, 0.5);
				nodes.add(node(g, own, isWorn, gain));
				if (own && wearsHere(g))
				{
					here = steps.size();
				}
			}
			if (nodes.isEmpty())
			{
				continue;
			}
			nodes.sort(Comparator.comparing((Progression.Node n) -> !n.owned));
			steps.add(new Progression.Step(i == 0 ? "Wiki's best" : "Wiki tier " + (i + 1) + " of " + tiers.length,
				Collections.unmodifiableList(nodes), 0));
		}
		GearItem weapon = set[Slot.WEAPON.ordinal()];
		String note = (here < 0 ? "Nothing you own is in the Wiki's table for this slot. " : "")
			+ (skipped ? "Ammo your " + (weapon == null ? "weapon" : weapon.name) + " can't fire is left out." : "");
		return new Progression(label(s), slot.label(), "The Wiki's recommended gear vs " + monster,
			Collections.unmodifiableList(steps), here, 0, note.isEmpty() ? null : note.trim());
	}

	/** A tree node: what it costs (GE price, else how it's got) and what you still need to wear it. */
	private Progression.Node node(GearItem g, boolean own, boolean worn, double gain)
	{
		String cost;
		int p = g.tradeable ? prices.buy(g.id) : 0;
		if (own)
		{
			cost = "You have it";
		}
		else if (p > 0)
		{
			cost = Upgrade.gp(p) + " on the GE";
		}
		else if (g.sources.length > 0)
		{
			Source src = g.sources[0];
			cost = src.type == Source.Type.DROP ? "Drop: " + src.from
				: src.type == Source.Type.SHOP ? "Shop: " + src.from + (src.price > 0 ? " (" + src.price + " "
				+ src.currency + ")" : "")
				: "Make" + (src.materials.length > 0 ? " from " + String.join(", ", src.materials) : "");
		}
		else
		{
			cost = g.tradeable ? "No GE price yet" : "Untradeable";
		}
		return new Progression.Node(g, own, worn, gain, cost, needs(g));
	}

	// ---- skilling --------------------------------------------------------------------------------------------------

	private void tools(Map<String, List<Upgrade>> out)
	{
		// your best tool per skill, over all its ladders: a dragon axe means no bronze felling axe
		Map<String, Integer> bestLevel = new HashMap<>();
		Map<String, String> bestPage = new HashMap<>();
		for (Ladder l : ds.ladders())
		{
			if (!l.key.startsWith("skill:"))
			{
				continue;
			}
			String skill = l.key.substring(6, l.key.indexOf('/'));
			for (int i = 0; i < l.size(); i++)
			{
				GearItem g = en.itemOnPage(l.page(i));
				int lvl = g == null ? 0 : Math.max(1, g.requiredLevel(Skills.index(skill)));
				if (ownedPages.contains(l.page(i)) && lvl > bestLevel.getOrDefault(skill, -1))
				{
					bestLevel.put(skill, lvl);
					bestPage.put(skill, l.page(i));
				}
			}
		}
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
			if (bestLevel.getOrDefault(skill, -1) > ownedLevel)
			{
				ownedLevel = bestLevel.get(skill);   // a better tool on another ladder sets the floor
				ownedPage = bestPage.get(skill);
			}
			// one rung per level above yours that you can use: every version at a level competes on cost
			Map<Integer, List<GearItem>> atLevel = new TreeMap<>();
			for (int i = 0; i < l.size(); i++)
			{
				GearItem g = en.itemOnPage(l.page(i));
				if (g == null || !wearsHere(g) || !obtainable(g) || en.cosmetic(g))
				{
					continue;
				}
				int lvl = Math.max(1, g.requiredLevel(si));
				if (lvl > ownedLevel)
				{
					atLevel.computeIfAbsent(lvl, k -> new ArrayList<>()).add(g);
				}
			}
			GearItem owned = ownedPage == null ? null : en.itemOnPage(ownedPage);
			List<GearItem> from = owned == null ? Collections.<GearItem>emptyList() : List.of(owned);
			String slot = cap(l.key.substring(l.key.indexOf('/') + 1));
			String was = ownedPage != null ? ownedPage + " → " : "";
			for (Map.Entry<Integer, List<GearItem>> e : atLevel.entrySet())
			{
				int steps = 0;   // this ladder's level steps above yours, up to this one
				for (int lv : levels)
				{
					steps += lv > ownedLevel && lv <= e.getKey() ? 1 : 0;
				}
				Upgrade best = null;
				for (GearItem g : e.getValue())
				{
					Upgrade u = cost(skill, slot, from, g, steps, "+" + steps + (steps == 1 ? " tier" : " tiers") + " ("
						+ was + g.page() + ")", steps * TIER_WORTH);
					if (best == null || u.score > best.score)
					{
						best = u;
					}
				}
				out.computeIfAbsent(skill, k -> new ArrayList<>()).add(best);
			}
		}
	}

	private static String cap(String s)
	{
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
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
				else if (wearsHere(g) && obtainable(g) && !en.cosmetic(g))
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
				out.computeIfAbsent(skill, k -> new ArrayList<>()).add(cost(skill, "Outfit · " + cap(slot),
					Collections.emptyList(), g, xp, String.format("+%.1f%% %s XP%s", xp, skill,
						completes ? " (completes the set)" : ""), xp / 100));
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

	/**
	 * @param slot  the track: "Head", "Pickaxe"
	 * @param from  what you use there now
	 * @param norm  the gain on the Overall scale (a DPS fraction, tool tiers × 5%, outfit XP / 100)
	 */
	private Upgrade cost(String group, String slot, List<GearItem> from, GearItem g, double gain, String gainLabel,
		double norm)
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
				return new Upgrade(group, slot, from, g, gain, gainLabel, steps, Collections.emptyList(), effort.gp,
					Long.MIN_VALUE, effort.hours, iron ? norm / (effort.hours + 0.05) : -1, Upgrade.Afford.NOW, 0);
			}
			steps.add(new Step(Kind.NEED, g.name + ": " + describe(g), 0, 0));
			return new Upgrade(group, slot, from, g, gain, gainLabel, steps, Collections.emptyList(), Long.MIN_VALUE,
				Long.MIN_VALUE, Double.NaN, -1, Upgrade.Afford.NOW, 0);
		}
		List<Step> sales = new ArrayList<>();
		long replacedGp = 0, unusedGp = 0;
		Set<Integer> counted = new HashSet<>();
		for (Owned r : retired(g))
		{
			if (!r.item.tradeable)
			{
				continue;   // only what the GE takes is ever suggested to go
			}
			Step sale = Worth.of(r.item, r.quantity, prices, iron);
			counted.add(r.item.id);
			if (sale.gp > 0)
			{
				replacedGp += sale.gp;
				sales.add(sale);
			}
		}
		for (GearItem f : from)
		{   // what you'd stop wearing for this, even if it keeps a niche (a faceguard's prayer bonus)
			if (f.tradeable && !keep.contains(f.name) && counted.add(f.id))
			{
				Step sale = Worth.of(f, 1, prices, iron);
				if (sale.gp > 0)
				{
					replacedGp += sale.gp;
					sales.add(new Step(sale.kind, sale.what + ", replaced in your setup", sale.gp, 0, sale.itemId));
				}
			}
		}
		for (Owned r : bySlot.getOrDefault(Purpose.ladderSlot(g), Collections.emptyList()))
		{
			if (alreadyRedundant.contains(r.item.id) && !keep.contains(r.item.name) && sameJob(r, group)
				&& counted.add(r.item.id))
			{
				Step sale = Worth.of(r.item, r.quantity, prices, iron);
				if (sale.gp > 0)
				{
					unusedGp += sale.gp;
					sales.add(new Step(sale.kind, sale.what + ", already unused", sale.gp, 0, sale.itemId));
				}
			}
		}
		steps.addAll(get.steps);
		long net = get.gp - replacedGp;
		long funds = cash + replacedGp + unusedGp;
		Upgrade.Afford afford = get.gp <= cash ? Upgrade.Afford.NOW
			: get.gp <= funds ? Upgrade.Afford.WITH_SALES : Upgrade.Afford.SHORT;
		double score;
		if (iron)
		{
			score = norm / (get.hours + 0.05);
		}
		else
		{
			// gain per million gp, plus a million: a +0.5% ring for 12k shouldn't outrank +6% for 6m; free ones (what
			// they replace pays for them) score their whole gain
			score = norm / (Math.max(0, net) / 1e6 + 1);
		}
		return new Upgrade(group, slot, from, g, gain, gainLabel, steps, Collections.unmodifiableList(sales), get.gp,
			iron && get.gp == 0 ? Long.MIN_VALUE : net, iron ? get.hours : (get.hours > 0 ? get.hours : Double.NaN),
			score, afford, afford == Upgrade.Afford.SHORT ? get.gp - funds : 0);
	}

	/** Whether an owned item does this group's job: melee gear (or tank armour) for Melee, a Mining tool for Mining. */
	private static boolean sameJob(Owned r, String group)
	{
		for (Purpose p : r.purposes)
		{
			switch (p.role)
			{
				case MELEE:
				case TANK:
					if (group.equals("Melee"))
					{
						return true;
					}
					break;
				case RANGED:
				case MAGIC:
					if (group.equals(p.role.label))
					{
						return true;
					}
					break;
				case TOOL:
				case OUTFIT:
					if (group.equals(p.detail))
					{
						return true;
					}
					break;
				default:
			}
		}
		return false;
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
		return g.slot == Slot.AMMO && (Engine.projectile(g) || g.rstr != 0 || g.atk[GearItem.RANGED] > 0)
			|| "Thrown".equals(g.style) || "Chinchompas".equals(g.style);   // a blessing is one item, not a stack
	}

	private static String times(int qty, String name)
	{
		return Worth.times(qty, name);
	}

	/**
	 * Main: the GE, or a coin shop when that's cheaper. Buying parts and making it only when the item itself can't be
	 * bought: this is a progression plan, not a crafting margin. Null when none has a price.
	 */
	private Path cheapest(GearItem g, int qty)
	{
		Path best = null;
		int price = g.tradeable ? prices.buy(g.id) : 0;
		if (price > 0)
		{
			long gp = (long) price * qty;
			best = new Path(List.of(new Step(Kind.BUY, times(qty, g.name), -gp, 0, g.id)), gp, 0);
		}
		for (Source s : g.sources)
		{
			Path p = null;
			if (s.type == Source.Type.SHOP && coins(s) && s.price >= 0)   // 0: a free reward (Rada's blessings)
			{
				long gp = (long) s.price * qty;
				p = new Path(List.of(new Step(Kind.SHOP, times(qty, g.name) + " (" + s.from + ")", -gp, 0, g.id)), gp, 0);
			}
			else if (s.type == Source.Type.MAKE && price <= 0 && qty == 1 && skillsMet(s))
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
			steps.add(new Step(Kind.BUY, (s.quantities[i] > 1 ? s.quantities[i] + " × " : "") + s.materials[i], -cost, 0,
				s.materialIds[i]));
		}
		steps.add(new Step(Kind.MAKE, g.name + (have.isEmpty() ? "" : " from your " + String.join(", ", have)), 0, 0,
			g.id));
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
		steps.add(new Step(Kind.MAKE, g.name, 0, 0, g.id));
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
}
