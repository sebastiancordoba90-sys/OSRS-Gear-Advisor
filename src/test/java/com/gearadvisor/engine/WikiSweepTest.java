package com.gearadvisor.engine;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Monster;
import com.gearadvisor.data.Rec;
import com.gearadvisor.data.Slot;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.Assume;
import org.junit.Test;
import static org.junit.Assert.assertTrue;

/**
 * The Wiki sweep: every monster with a Wiki recommended-equipment table, every style it has one for, run on a saved
 * account (BankSnapshotPlugin) and compared slot by slot with the Wiki's tiers. Hard faults (gear you don't have or
 * can't wear, two items in a slot, ammo the weapon can't fire, half a void set, vampyre-only gear elsewhere) fail it;
 * the Wiki comparison is a report. Skipped without -Psnapshot=FILE.
 */
public class WikiSweepTest
{
	private static final String[] STYLES = {"melee", "ranged", "magic"};
	private static final Focus.View[] VIEWS = {Focus.View.MELEE, Focus.View.RANGED, Focus.View.MAGIC};
	private static final String[] LABELS = {"Melee", "Ranged", "Magic"};

	private Dataset ds;
	private final Map<String, List<String>> hard = new TreeMap<>(), soft = new TreeMap<>();

	@Test
	public void everyWikiTableOnTheSavedAccount() throws IOException
	{
		String file = System.getProperty("gearadvisor.snapshot");
		Assume.assumeTrue("no snapshot", file != null && Files.exists(Paths.get(file)));
		JsonObject snap = new JsonParser().parse(new String(Files.readAllBytes(Paths.get(file)),
			StandardCharsets.UTF_8)).getAsJsonObject();
		ds = Dataset.loadBundled();
		Engine engine = new Engine(ds);
		AccountType account = AccountType.MAIN;
		for (AccountType t : AccountType.values())
		{
			if (t.toString().equals(snap.get("account").getAsString()) || t.name().equals(snap.get("account").getAsString()))
			{
				account = t;
			}
		}
		PlayerState player = new PlayerState(account,
			ints(snap.getAsJsonArray("levels")), snap.get("unlocks").getAsInt(), strings(snap.get("quests")),
			strings(snap.get("diaries")));
		Map<Integer, Integer> bank = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> c : snap.getAsJsonObject("containers").entrySet())
		{
			for (JsonElement e : c.getValue().getAsJsonArray())
			{
				JsonArray p = e.getAsJsonArray();
				bank.merge(p.get(0).getAsInt(), p.get(1).getAsInt(), Integer::sum);
			}
		}
		int[] ids = new int[bank.size()], qty = new int[bank.size()];
		int k = 0;
		for (Map.Entry<Integer, Integer> e : bank.entrySet())
		{
			ids[k] = e.getKey();
			qty[k++] = e.getValue();
		}
		Prices prices = prices();

		Set<String> names = new LinkedHashSet<>(ds.monsterNames(true));
		names.addAll(ds.monsterNames(false));
		ds.parts().values().forEach(names::addAll);
		int runs = 0;
		long t0 = System.nanoTime();
		for (String name : names)
		{
			Monster m = ds.monster(name);
			if (m == null || m.recs().isEmpty())
			{
				continue;
			}
			for (int s = 0; s < 3; s++)
			{
				List<Rec> tables = new ArrayList<>();
				for (Rec r : m.recs())
				{
					if (r.style.equals(STYLES[s]))
					{
						tables.add(r);
					}
				}
				if (tables.isEmpty())
				{
					continue;
				}
				// as searched, then on a slayer task, then under each attack style the view offers
				List<Object[]> variants = new ArrayList<>();
				variants.add(new Object[]{"", false, null});
				if (m.task())
				{
					variants.add(new Object[]{" (on task)", true, null});
				}
				for (Focus.Weapon w : Focus.Weapon.values())
				{
					if (w.view == VIEWS[s])
					{
						variants.add(new Object[]{" (" + w.label + ")", false, w});
					}
				}
				for (Object[] v : variants)
				{
					Focus.Weapon w = (Focus.Weapon) v[2];
					Analysis a = engine.analyse(player, ids, qty, Collections.emptySet(), prices, Limits.NONE,
						new Focus(VIEWS[s], Focus.Target.ANY, name, null, (boolean) v[1], w, null, null));
					runs++;
					Analysis.Setup setup = null;
					for (Analysis.Setup st : a.setups)
					{
						if (st.style.equals(LABELS[s]))
						{
							setup = st;
						}
					}
					String where = name + " / " + LABELS[s] + v[0];
					if (((String) v[0]).isEmpty())
					{
						check(where, m, setup, tables, a, player, bank.keySet());
					}
					else
					{
						variant(where, m, setup, (boolean) v[1], w, player, bank.keySet());
					}
				}
			}
		}
		// no monster picked: every target and kind of monster, each style and attack style, off and on task
		for (int s = 0; s < 3; s++)
		{
			for (Focus.Target t : Focus.Target.values())
			{
				List<String> types = new ArrayList<>();
				types.add(null);
				if (t == Focus.Target.ANY)
				{
					for (String[] kind : Focus.TYPES)
					{
						types.add(kind[0]);
					}
				}
				for (String type : types)
				{
					for (Focus.Weapon w : Focus.Weapon.values())
					{
						if (w.view != null && w.view != VIEWS[s])
						{
							continue;
						}
						for (boolean task : new boolean[]{false, true})
						{
							Analysis a = engine.analyse(player, ids, qty, Collections.emptySet(), prices, Limits.NONE,
								new Focus(VIEWS[s], t, null, type, task, w, null, null));
							runs++;
							for (Analysis.Setup st : a.setups)
							{
								if (st.style.equals(LABELS[s]))
								{
									String where = "(" + t + (type == null ? "" : ", " + type) + ") / " + LABELS[s] + " ("
										+ w.label + (task ? ", on task" : "") + ")";
									check(where, null, st, null, null, player, bank.keySet());
									if (st.dps <= 0 && w == Focus.Weapon.ANY)
									{
										add(soft, "0 DPS with no monster picked", where);
									}
								}
							}
						}
					}
				}
			}
		}
		StringBuilder out = new StringBuilder();
		out.append(String.format("%d monster/style runs in %d ms%n", runs, (System.nanoTime() - t0) / 1_000_000));
		print(out, "HARD", hard);
		print(out, "WIKI", soft);
		System.out.println(out);
		String report = System.getProperty("gearadvisor.sweepReport");
		if (report != null)
		{
			Files.write(Paths.get(report), out.toString().getBytes(StandardCharsets.UTF_8));
		}
		assertTrue(hard.size() + " kinds of hard fault, see the report", hard.isEmpty());
	}

	/** A variant run (on task, or one attack style): the hard checks, and what the variant itself must do. */
	private void variant(String where, Monster m, Analysis.Setup setup, boolean task, Focus.Weapon w,
		PlayerState player, Set<Integer> owned)
	{
		Map<String, List<String>> keep = new TreeMap<>(soft);
		check(where, m, setup, null, null, player, owned);
		soft.clear();
		soft.putAll(keep);
		if (setup == null)
		{
			return;
		}
		GearItem weapon = null, head = null;
		for (GearItem g : setup.items)
		{
			weapon = Loadouts.slotOf(g) == Slot.WEAPON ? g : weapon;
			head = Loadouts.slotOf(g) == Slot.HEAD ? g : head;
		}
		if (task)
		{
			boolean helm = false;
			for (Integer id : owned)
			{
				GearItem g = ds.get(id);
				helm |= g != null && g.slot == Slot.HEAD && g.hasTag("slayer-task") && player.canWear(g)
					&& (setup.style.equals("Melee") || g.name.contains("(i)"));
			}
			boolean salve = setup.items.stream().anyMatch(g -> g.name.startsWith("Salve amulet") && g.name.contains("e"));
			if (helm && setup.dps > 0 && (head == null || !head.hasTag("slayer-task")) && !salve)
			{
				add(soft, "on task without the slayer helmet", where + ": " + head);
			}
		}
		if (w != null && weapon != null && setup.dps > 0)
		{
			String st = weapon.style;
			boolean ok = w == Focus.Weapon.BOWS ? st.equals("Bow") : w == Focus.Weapon.CROSSBOWS ? st.equals("Crossbow")
				: w != Focus.Weapon.THROWN || st.equals("Thrown") || st.equals("Chinchompas");
			if (!ok)
			{
				add(soft, "weapon outside the chosen attack style", where + ": " + weapon.name + " (" + st + ")");
			}
		}
		if (w != null && setup.dps <= 0)
		{
			add(soft, "0 DPS under an attack style (none of yours fits?)", where);
		}
	}

	private void check(String where, Monster m, Analysis.Setup setup, List<Rec> tables, Analysis a,
		PlayerState player, Set<Integer> owned)
	{
		if (setup == null)
		{
			add(hard, "no setup for the style", where);
			return;
		}
		List<GearItem> items = setup.items;
		Map<Slot, List<GearItem>> bySlot = new HashMap<>();
		GearItem weapon = null, cape = null;
		int voids = 0;
		boolean vampyre = m == null || m.is("vampyre1") || m.is("vampyre2") || m.is("vampyre3");
		for (GearItem g : items)
		{
			Slot sl = Loadouts.slotOf(g);
			bySlot.computeIfAbsent(sl, x -> new ArrayList<>()).add(g);
			if (sl == Slot.WEAPON)
			{
				weapon = g;
			}
			if (sl == Slot.CAPE)
			{
				cape = g;
			}
			if (!owned.contains(g.id))
			{
				add(hard, "wears gear you don't have", where + ": " + g.name);
			}
			if (!player.canWear(g))
			{
				add(hard, "wears gear you can't wear", where + ": " + g.name);
			}
			if (Loadouts.loose(g))
			{
				voids++;
			}
			if (g.hasTag("target:vampyres") && !vampyre)
			{
				add(hard, "vampyre-only gear elsewhere", where + ": " + g.name);
			}
		}
		for (Map.Entry<Slot, List<GearItem>> e : bySlot.entrySet())
		{
			List<GearItem> l = e.getValue();
			boolean quiverPair = e.getKey() == Slot.AMMO && l.size() == 2 && cape != null
				&& cape.name.startsWith("Dizana's quiver") && (Loadouts.blessing(l.get(0)) ^ Loadouts.blessing(l.get(1)));
			if (l.size() > 1 && !quiverPair)
			{
				add(hard, "two items in one slot", where + ": " + l);
			}
		}
		if (weapon != null && weapon.slot == Slot.TWO_HANDED && bySlot.containsKey(Slot.SHIELD))
		{
			add(hard, "shield with a two-hander", where + ": " + weapon.name + " + " + bySlot.get(Slot.SHIELD));
		}
		if (voids > 0 && voids < 4)
		{
			add(hard, "part of a void set", where + ": " + voids + " pieces");
		}
		for (GearItem g : bySlot.getOrDefault(Slot.AMMO, List.of()))
		{
			boolean ranged = Engine.projectile(g) || g.rstr != 0 || g.atk[GearItem.RANGED] > 0;
			if (ranged && LABELS[1].equals(setup.style) && weapon != null && !Dps.firesAmmo(weapon, g))
			{
				add(hard, "ammo the weapon can't fire", where + ": " + weapon.name + " + " + g.name);
			}
		}
		if (setup.spec != null && !owned.contains(setup.spec.id))
		{
			add(hard, "spec weapon you don't have", where + ": " + setup.spec.name);
		}

		if (tables == null)
		{
			return;
		}
		// ---- the Wiki comparison: the table the setup follows most --------------------------------------------
		Rec best = null;
		int most = -1;
		for (Rec r : tables)
		{
			int n = 0;
			for (GearItem g : items)
			{
				if (tier(r, g) >= 0)
				{
					n++;
				}
			}
			if (n > most)
			{
				most = n;
				best = r;
			}
		}
		int index = a.fitting().table(setup.style);
		Rec rec = index < 0 ? best : m.recs().get(index);
		String followed = index < 0 ? null : rec.label;
		if (followed == null)
		{
			add(soft, "follows no Wiki table (the DPS pick)", where + String.format(" %.2f DPS, weapon %s", setup.dps,
				weapon == null ? "none" : weapon.name));
		}
		if (setup.dps <= 0 && m.hitBy(LABELS[0].equals(setup.style) ? Monster.HIT_MELEE
			: LABELS[1].equals(setup.style) ? Monster.HIT_RANGED : Monster.HIT_MAGIC))
		{
			add(soft, "0 DPS though the Wiki has a table", where + " (" + rec.label + ")");
		}
		Analysis.Fitting fit = a.fitting();
		String show = System.getProperty("gearadvisor.sweepShow", "");
		if (!show.isEmpty() && (where + "|").matches("(?i).*(" + show + ").*"))
		{   // the setup and its table, slot by slot
			StringBuilder d = new StringBuilder(where + " follows [" + followed + "] " + String.format("%.2f DPS", setup.dps));
			for (Slot sl : Slot.values())
			{
				if (sl == Slot.TWO_HANDED || sl == Slot.OTHER)
				{
					continue;
				}
				d.append("\n    ").append(sl.label()).append(": ").append(bySlot.getOrDefault(sl, List.of()));
				if (rec.covers(sl))
				{
					d.append("   wiki:");
					int[][] tiers = rec.tiers(sl);
					for (int i = 0; i < tiers.length; i++)
					{
						d.append(" ").append(i + 1).append("=");
						for (int id : tiers[i])
						{
							GearItem w = ds.get(id);
							d.append(w == null ? "#" + id : w.name).append(owned.contains(id) ? "*" : "").append("/");
						}
					}
				}
			}
			add(soft, " SHOW", d.toString());
		}
		for (Slot sl : Slot.values())
		{
			if (sl == Slot.TWO_HANDED || sl == Slot.OTHER || !rec.covers(sl))
			{
				continue;
			}
			List<GearItem> worn = bySlot.getOrDefault(sl, List.of());
			GearItem pick = worn.isEmpty() ? null : worn.get(0);
			for (GearItem g : worn)
			{
				if (!Loadouts.blessing(g) || worn.size() == 1)
				{
					pick = g;
				}
			}
			int pickTier = pick == null ? Integer.MAX_VALUE : tier(rec, pick);
			// your best item the table lists for the slot that you can wear
			GearItem want = null;
			int wantTier = Integer.MAX_VALUE;
			for (Integer id : owned)
			{
				GearItem g = ds.get(id);
				if (g == null || Loadouts.slotOf(g) != sl || !player.canWear(g) || !Upgrades.fits(worn(items), g))
				{
					continue;   // ammo the weapon can't fire is no option
				}
				int t = tier(rec, g);
				if (t >= 0 && t < wantTier)
				{
					want = g;
					wantTier = t;
				}
			}
			if (want != null && Loadouts.loose(want) && voids == 0)
			{
				continue;   // void is weighed as the whole set, against the table's tiers in all four slots
			}
			if (want == null || pick != null && pickTier >= 0 && pickTier <= wantTier)
			{
				continue;
			}
			if (sl == Slot.SHIELD && pick == null && weapon != null && weapon.slot == Slot.TWO_HANDED)
			{
				if (tier(rec, weapon) < 0 && ownsListedOneHander(rec, owned, player))
				{
					add(soft, "unlisted two-hander over a listed shield", where + " [" + rec.label + "] " + weapon.name
						+ " vs your " + want.name);
				}
				continue;
			}
			List<GearItem> tried = fit.tryOn(setup.style, items, want);
			double now = fit.dps(setup.style, items);
			String dps = tried == null ? "can't go on" : String.format("DPS %.2f -> %.2f", now,
				fit.dps(setup.style, tried));
			String what = where + " [" + rec.label + "] " + sl.label() + ": "
				+ (pick == null ? "empty" : pick.name + (pickTier < 0 ? " (unlisted)" : " (tier " + (pickTier + 1) + ")"))
				+ " vs your " + want.name + " (tier " + (wantTier + 1) + "), " + dps;
			boolean worse = tried != null && fit.dps(setup.style, tried) > now + 1e-6;
			add(soft, worse ? "Wiki pick you own does MORE DPS" : pick == null ? "slot left empty"
				: pickTier < 0 ? "unlisted pick kept over a listed one" : "lower Wiki tier kept", what);
		}
		// the spec
		int[][] special = rec.special();
		if (special != null && special.length > 0)
		{
			int specTier = setup.spec == null ? -1 : tierIn(special, setup.spec);
			for (Analysis.Spec o : setup.specs)
			{
				int t = tierIn(special, o.item);
				if (o.owned && o.usable && t >= 0 && (specTier < 0 || t < specTier))
				{
					add(soft, "better Wiki spec you own not brought", where + " [" + rec.label + "]: " + (setup.spec == null
						? "none" : setup.spec.name + " (tier " + (specTier + 1) + ")") + " vs " + o.item.name + " (tier "
						+ (t + 1) + ", " + o.note + ")");
					break;
				}
			}
		}
	}

	private static GearItem[] worn(List<GearItem> items)
	{
		GearItem[] set = new GearItem[Slot.values().length];
		for (GearItem g : items)
		{
			int i = Loadouts.slotOf(g).ordinal();
			if (set[i] == null || !Loadouts.blessing(g))
			{
				set[i] = g;
			}
		}
		return set;
	}

	private boolean ownsListedOneHander(Rec rec, Set<Integer> owned, PlayerState player)
	{
		for (Integer id : owned)
		{
			GearItem g = ds.get(id);
			if (g != null && g.slot == Slot.WEAPON && player.canWear(g) && tier(rec, g) >= 0)
			{
				return true;
			}
		}
		return false;
	}

	/** The item's tier in the table's slot (0 is best), by id or by its family; -1 when it isn't listed. */
	private int tier(Rec r, GearItem g)
	{
		int t = r.tierOf(Loadouts.slotOf(g), g.id);
		if (t >= 0)
		{
			return t;
		}
		int[][] tiers = r.tiers(Loadouts.slotOf(g));
		return tiers == null ? -1 : tierIn(tiers, g);
	}

	private int tierIn(int[][] tiers, GearItem g)
	{
		String fam = Upgrades.family(g.name);
		for (int i = 0; i < tiers.length; i++)
		{
			for (int id : tiers[i])
			{
				GearItem w = ds.get(id);
				if (id == g.id || w != null && Upgrades.family(w.name).equals(fam))
				{
					return i;
				}
			}
		}
		return -1;
	}

	private static void add(Map<String, List<String>> into, String kind, String what)
	{
		into.computeIfAbsent(kind, x -> new ArrayList<>()).add(what);
	}

	private static void print(StringBuilder out, String head, Map<String, List<String>> m)
	{
		for (Map.Entry<String, List<String>> e : m.entrySet())
		{
			out.append(String.format("%n%s %s (%d)%n", head, e.getKey(), e.getValue().size()));
			for (String s : new LinkedHashSet<>(e.getValue()))
			{
				out.append("  ").append(s).append('\n');
			}
		}
	}

	private static int[] ints(JsonArray a)
	{
		int[] out = new int[a.size()];
		for (int i = 0; i < out.length; i++)
		{
			out[i] = a.get(i).getAsInt();
		}
		return out;
	}

	private static Set<String> strings(JsonElement e)
	{
		if (e == null || e.isJsonNull())
		{
			return null;
		}
		Set<String> out = new HashSet<>();
		e.getAsJsonArray().forEach(x -> out.add(x.getAsString()));
		return out;
	}

	/** Every tradeable at twice its alch value (the picks don't depend on prices). */
	private Prices prices()
	{
		List<Integer> l = new ArrayList<>();
		for (int i = 0; i < ds.size(); i++)
		{
			if (ds.at(i).tradeable)
			{
				l.add(i);
			}
		}
		int[] ids = new int[l.size()], gp = new int[l.size()];
		for (int k = 0; k < ids.length; k++)
		{
			ids[k] = ds.at(l.get(k)).id;
			gp[k] = Math.max(1, ds.at(l.get(k)).alch * 2);
		}
		return Prices.of(ids, gp, gp);
	}
}
