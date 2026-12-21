package com.gearadvisor.engine;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Skills;
import com.gearadvisor.data.Source;
import com.gearadvisor.engine.Upgrade.Kind;
import com.gearadvisor.engine.Upgrade.Step;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Upgrade paths and their cost, on the bundled dataset with made-up prices so every number can be checked by hand. */
public class UpgradesTest
{
	private static Dataset ds;
	private static Engine engine;

	@BeforeClass
	public static void load() throws IOException
	{
		ds = Dataset.loadBundled();
		engine = new Engine(ds);
	}

	@Test
	public void mainSellsTheWholeRetiredStackAfterTaxAndBuysAStackOfTheUpgrade()
	{
		// amethyst arrows priced to come first: a profit, as the 500 rune arrows sell for more than they cost
		Prices p = prices("Rune arrow", 300, "Amethyst arrow", 1);
		Analysis a = analyse(AccountType.MAIN, levels(75), p, new String[]{"Magic shortbow", "Rune arrow"},
			new int[]{1, 500});
		Upgrade u = rung(a, "Ranged", "Amethyst arrow");
		long sold = 500L * (300 - Prices.tax(300));   // 2% tax per arrow: 6 gp
		assertEquals(500L * 294, sold);
		assertStep(u, Kind.SELL, "500 × Rune arrow", sold);
		assertStep(u, Kind.BUY, "500 × Amethyst arrow", -500L);
		assertEquals(500L - sold, u.netGp);
		assertEquals(500L, u.price);
		assertTrue(u.gain > 0);
		assertEquals("Costs 500", u.costLabel());
	}

	@Test
	public void mainBuysTheFinishedItemRatherThanItsParts()
	{
		// 9 infernal plates cost a little less than the helm: a main still just buys the helm
		Prices p = prices("Oathplate helm", 74_000_000, "Infernal plate", 8_000_000);
		Analysis a = analyse(AccountType.MAIN, levels(99), p, new String[]{"Abyssal whip", "Neitiznot faceguard"},
			new int[]{1, 1});
		Upgrade u = rung(a, "Melee", "Oathplate helm");
		assertEquals(u.steps.toString(), 1, u.steps.size());
		assertStep(u, Kind.BUY, "Oathplate helm", -74_000_000L);
		assertEquals(74_000_000L, u.price);
	}

	@Test
	public void theGearAnUpgradeReplacesIsSoldForItsSlotButNeverAnUntradeable()
	{
		// the helm takes the berserker helm's place in your melee set: it sells; the untradeable faceguard never does
		Prices p = prices("Oathplate helm", 74_000_000, "Berserker helm", 26_000_000);
		Analysis a = analyse(AccountType.MAIN, levels(99), p, new String[]{"Abyssal whip", "Berserker helm"},
			new int[]{1, 1});
		Upgrade u = rung(a, "Melee", "Oathplate helm");
		assertEquals("Berserker helm", u.from.get(0).name);
		Step sale = null;
		for (Step s : u.sales)
		{
			if (s.what.startsWith("Berserker helm"))
			{
				sale = s;
			}
		}
		assertNotNull("berserker helm among the sales: " + u.sales, sale);
		assertEquals(26_000_000 - Prices.tax(26_000_000), sale.gp);
		Analysis face = analyse(AccountType.MAIN, levels(99), p, new String[]{"Abyssal whip", "Neitiznot faceguard"},
			new int[]{1, 1});
		assertTrue(rung(face, "Melee", "Oathplate helm").sales.stream().noneMatch(s -> s.what.contains("faceguard")));
	}

	@Test
	public void affordabilityCountsYourCashThenWhatTheSlotCanSell()
	{
		Prices p = prices("Oathplate helm", 74_000_000, "Berserker helm", 26_000_000);
		String[] bank = {"Abyssal whip", "Berserker helm", "Coins"};
		Upgrade rich = rung(analyseCash(p, bank, 80_000_000), "Melee", "Oathplate helm");
		Upgrade selling = rung(analyseCash(p, bank, 50_000_000), "Melee", "Oathplate helm");
		Upgrade poor = rung(analyseCash(p, bank, 1_000_000), "Melee", "Oathplate helm");
		assertEquals(Upgrade.Afford.NOW, rich.afford);
		assertEquals(Upgrade.Afford.WITH_SALES, selling.afford);
		assertEquals(Upgrade.Afford.SHORT, poor.afford);
		assertEquals(74_000_000L - 1_000_000 - poor.salesGp(), poor.shortfall);
		assertTrue(poor.affordLabel(), poor.affordLabel().startsWith("Short"));
	}

	@Test
	public void aTrackClimbsAndItsPickIsTheBestValueYouCanAfford()
	{
		Prices p = prices();
		Analysis a = analyseCash(p, new String[]{"Abyssal whip", "Coins"}, 2_000_000);
		assertFalse(a.tracks.get("Melee").isEmpty());
		for (Analysis.Track t : a.tracks.get("Melee"))
		{
			for (int i = 1; i < t.rungs.size(); i++)
			{
				Upgrade lo = t.rungs.get(i - 1), hi = t.rungs.get(i);
				assertTrue(t + ": each rung does more", hi.gain > lo.gain);
				assertTrue(t + ": and costs at least as much", hi.netGp >= lo.netGp);
			}
			assertTrue(t.rungs.contains(t.pick));
			for (Upgrade u : t.rungs)
			{
				if (u.afford != Upgrade.Afford.SHORT && t.pick.afford != Upgrade.Afford.SHORT)
				{
					assertTrue(t + ": the pick scores best of what you can afford", u.score <= t.pick.score);
				}
				assertEquals(t.slot, u.slot);
			}
		}
	}

	@Test
	public void overallTakesEachGroupsPickAffordableFirst()
	{
		Analysis a = analyseCash(prices(), new String[]{"Abyssal whip", "Magic shortbow", "Rune arrow", "Rune pickaxe",
			"Coins"}, 500_000);
		assertFalse(a.overall.isEmpty());
		boolean shortSeen = false;
		Set<String> groups = new HashSet<>();
		for (Upgrade u : a.overall)
		{
			assertTrue("one pick per group: " + a.overall, groups.add(u.group));
			assertFalse("affordable picks come first: " + a.overall, shortSeen && u.afford != Upgrade.Afford.SHORT);
			shortSeen |= u.afford == Upgrade.Afford.SHORT;
			assertTrue("a skill you have no tool for stays out of Overall: " + u, !u.group.equals("Fishing"));
		}
		assertEquals(500_000L, a.cash);
	}

	@Test
	public void aSearchedMonsterIsWhatEveryStyleIsJudgedOnAndOneMeleeCantReachGetsOnlyAHalberd()
	{
		Prices p = prices();
		String[] bank = {"Abyssal whip", "Rune crossbow", "Mystic hat"};
		Analysis zulrah = engine.analyse(player(AccountType.MAIN), ids(bank), new int[]{1, 1, 1}, Collections.emptySet(),
			p, Limits.NONE, new Focus(Focus.View.OVERALL, Focus.Target.BOSSES, "Zulrah", null, null));
		Analysis.Setup melee = zulrah.setups.get(0);
		assertEquals("Melee", melee.style);
		assertEquals("a whip can't reach Zulrah", 0, melee.dps, 0);
		java.util.Set<Integer> listed = new java.util.HashSet<>();
		for (com.gearadvisor.data.Rec r : ds.monster("Zulrah").recs())
		{
			if (r.style.equals("melee"))
			{
				for (int[] tier : r.tiers(com.gearadvisor.data.Slot.WEAPON))
				{
					for (int id : tier)
					{
						listed.add(id);
					}
				}
			}
		}
		for (Analysis.Track t : zulrah.tracks.get("Melee"))
		{   // only what the Wiki's melee table brings gets there: a halberd's reach, or the atlatl
			if (t.slot.equals("Weapon") && t.pick != null)
			{
				assertTrue(t.pick.toString(), listed.contains(t.pick.target.id));
			}
		}
		assertTrue(zulrah.setups.get(1).dps > 0);
		Focus f = Focus.parse("MELEE", "BOSSES", "Vorkath", "Mining", "Tempoross");   // skill filters are skilling's
		assertEquals("Vorkath", f.monster);
		assertEquals(null, f.skill);
		assertEquals(null, f.activity);
		assertEquals(Focus.View.OVERALL, Focus.parse("nonsense", null, null, null, null).view);
		assertTrue(ds.monsterNames(true).contains("Zulrah"));
		assertFalse(ds.monsterNames(false).contains("Zulrah"));
	}

	@Test
	public void anActivityKeepsOnlyTheGearThatMattersThere()
	{
		Prices p = prices();
		String[] bank = {"Rune axe", "Lumberjack hat"};
		Analysis general = engine.analyse(player(AccountType.MAIN), ids(bank), new int[]{1, 1}, Collections.emptySet(),
			p, Limits.NONE, new Focus(Focus.View.SKILLING, null, null, "Woodcutting", null));
		Analysis felling = engine.analyse(player(AccountType.MAIN), ids(bank), new int[]{1, 1}, Collections.emptySet(),
			p, Limits.NONE, new Focus(Focus.View.SKILLING, null, null, "Woodcutting", "XP (felling axe)"));
		assertTrue(general.tracks.get("Woodcutting").stream().anyMatch(t -> t.slot.equals("Axe")));
		assertFalse(felling.tracks.get("Woodcutting").isEmpty());
		for (Analysis.Track t : felling.tracks.get("Woodcutting"))
		{
			assertFalse("felling for XP leaves out the plain axe: " + t.slot, t.slot.equals("Axe"));
		}
		assertEquals(Activity.GENERAL, Activity.of("Fishing").get(0));
	}

	@Test
	public void theSellListIsWorthOrderedAndLeavesOutUntradeables()
	{
		// the tentacle outdoes both scimitars, but the ornamented one is untradeable: never on the list
		Prices p = prices("Dragon scimitar", 100_000, "Rune scimitar", 15_000);
		Analysis a = analyse(AccountType.MAIN, levels(99), p, new String[]{"Dragon scimitar (or)", "Dragon scimitar",
			"Abyssal tentacle", "Rune scimitar", "Berserker helm", "Neitiznot faceguard"}, new int[]{1, 1, 1, 1, 1, 1});
		long last = Long.MAX_VALUE;
		for (Analysis.Suggestion s : a.redundant)
		{
			assertNotNull(s.worth);
			assertTrue("most valuable first: " + a.redundant, s.worth.gp <= last);
			assertTrue("only what the GE takes: " + s, s.item.tradeable);
			last = s.worth.gp;
		}
		Analysis.Suggestion dragon = a.redundant.stream().filter(s -> s.item.name.equals("Dragon scimitar")).findFirst()
			.orElseThrow(() -> new AssertionError("the tentacle outdoes the dragon scimitar: " + a.redundant));
		assertEquals(Disposal.SELL_GE, dragon.disposal);
		assertEquals(100_000 - Prices.tax(100_000), dragon.worth.gp);
		assertTrue(a.redundant.stream().noneMatch(s -> s.item.name.equals("Dragon scimitar (or)")));
	}

	@Test
	public void ironmanPaysInExpectedKillTime()
	{
		Analysis a = analyse(AccountType.IRONMAN, levels(75), Prices.NONE,
			new String[]{"Abyssal whip", "Mystic fire staff", "Fire cape", "Rune axe"}, new int[]{1, 1, 1, 1});
		int kills = 0;
		for (List<Upgrade> list : a.upgrades.values())
		{
			for (Upgrade u : list)
			{
				for (Step s : u.steps)
				{
					assertFalse("an ironman is never told to buy on the GE: " + u.steps, s.kind == Kind.BUY);
					if (s.kind == Kind.KILL)
					{
						kills++;
						// "Undead Lumberjack ×4 (1/4 drop)": the expected kills are one over the drop chance
						String n = s.what.replaceAll(".* ×(\\d+) \\(1/(\\d+) drop\\)", "$1/$2");
						String[] two = n.split("/");
						assertEquals(s.what, two[0], two[1]);
						assertTrue(s.hours > 0);
						assertEquals(s.hours, u.hours, 1e-9);
						assertEquals(Long.MIN_VALUE, u.netGp);   // no coins involved
						if (u.group.equals("Melee") || u.group.equals("Ranged") || u.group.equals("Magic"))
						{   // tools and outfits score on the Overall scale (a tier counts 5%)
							assertEquals(u.gain / (u.hours + 0.05), u.score, 1e-12);
						}
					}
				}
			}
		}
		assertTrue("no drop-based upgrade in " + a.upgrades, kills > 0);
	}

	@Test
	public void aToolUpgradeNamesTheBestToolYouCanUseOnce()
	{
		int[] lv = levels(75);
		lv[Skills.index("Mining")] = 61;   // dragon pickaxe yes, crystal (71) no
		Prices p = prices("Dragon pickaxe", 1000, "3rd Age pickaxe", 2_000_000_000);   // the same level: price decides
		Analysis a = analyse(AccountType.MAIN, lv, p, new String[]{"Rune pickaxe"}, new int[]{1});
		List<Upgrade> mining = a.upgrades.get("Mining");
		assertNotNull(mining);
		List<Upgrade> tools = new ArrayList<>();
		for (Upgrade u : mining)
		{
			if (u.gainLabel.contains("tier"))
			{
				tools.add(u);
			}
		}
		assertEquals("one pickaxe upgrade, not one per variant: " + tools, 1, tools.size());
		Upgrade u = tools.get(0);
		assertEquals("Dragon pickaxe", u.target.page());
		assertEquals(1, u.gain, 0);   // 41 → 61 is one level step, whatever variants sit at 61
		assertTrue(u.gainLabel, u.gainLabel.startsWith("+1 tier (Rune pickaxe → "));
	}

	@Test
	public void outfitPiecesAreWorthTheirXpBonus()
	{
		Analysis a = analyse(AccountType.IRONMAN, levels(75), Prices.NONE, new String[]{"Rune axe"}, new int[]{1});
		List<Upgrade> wc = a.upgrades.get("Woodcutting");
		assertNotNull(wc);
		Upgrade top = null;
		for (Upgrade u : wc)
		{
			if (u.target.page().startsWith("Lumberjack top"))
			{
				top = u;
			}
		}
		assertNotNull("lumberjack top in " + wc, top);
		assertEquals(0.8, top.gain, 1e-9);
		assertTrue(top.gainLabel, top.gainLabel.contains("Woodcutting XP"));
	}

	@Test
	public void withoutPricesAMainSeesOnlyAFewUnknownCostIdeasPerGroup()
	{
		Analysis a = analyse(AccountType.MAIN, levels(75), Prices.NONE,
			new String[]{"Abyssal whip", "Magic shortbow", "Rune arrow", "Mystic fire staff"}, new int[]{1, 1, 100, 1});
		for (Map.Entry<String, List<Upgrade>> e : a.upgrades.entrySet())
		{
			int unknown = 0;
			for (Upgrade u : e.getValue())
			{
				if (u.score < 0)
				{
					unknown++;
					assertEquals(Long.MIN_VALUE, u.netGp);
				}
			}
			assertTrue(e.getKey() + ": " + e.getValue(), unknown <= 2);
		}
	}

	@Test
	public void itemsThatDoExactlyTheSameAppearOnce()
	{
		// the same stats: the dearer one never makes a track (it does no more than a cheaper rung)
		Prices p = prices("Amulet of strength", 2, "Strength amulet (t)", 1);
		Analysis a = analyse(AccountType.MAIN, levels(75), p, new String[]{"Abyssal whip"}, new int[]{1});
		for (Analysis.Track t : a.tracks.get("Melee"))
		{
			for (Upgrade u : t.rungs)
			{
				assertFalse(t.toString(), u.target.name.equals("Amulet of strength"));
			}
		}
	}

	@Test
	public void aBudgetLeavesOutWhatItCantPayFor()
	{
		// every tradeable at 10m, so cheap coin shops rank first (Climbing boots 12, Culinaromancer's gloves 52-520)
		int[] ids = new int[ds.size()], gp = new int[ds.size()];
		for (int i = 0; i < ds.size(); i++)
		{
			ids[i] = ds.at(i).id;
			gp[i] = ds.at(i).tradeable ? 10_000_000 : 0;
		}
		Prices p = Prices.of(ids, gp, gp);
		String[] bank = {"Abyssal whip"};
		Analysis all = engine.analyse(new PlayerState(AccountType.MAIN, levels(75), Combat.PIETY), ids(bank),
			new int[]{1}, Collections.emptySet(), p, Limits.NONE);
		Analysis tight = engine.analyse(new PlayerState(AccountType.MAIN, levels(75), Combat.PIETY), ids(bank),
			new int[]{1}, Collections.emptySet(), p, new Limits(100, 0));
		long priced = all.upgrades.get("Melee").stream().filter(u -> u.score >= 0 && u.netGp > 100).count();
		assertTrue("without a budget, upgrades over 100 gp show: " + all.upgrades.get("Melee"), priced > 0);
		for (Upgrade u : tight.upgrades.get("Melee"))
		{
			assertTrue(u + " is over the budget", u.score < 0 || u.netGp <= 100);
		}
	}

	@Test
	public void anIronmansTimeLimitLeavesOutLongGrinds()
	{
		String[] bank = {"Abyssal whip", "Mystic fire staff", "Fire cape", "Rune axe"};
		Analysis a = engine.analyse(new PlayerState(AccountType.IRONMAN, levels(75), Combat.PIETY), ids(bank),
			new int[]{1, 1, 1, 1}, Collections.emptySet(), Prices.NONE, new Limits(0, 1));
		for (List<Upgrade> list : a.upgrades.values())
		{
			for (Upgrade u : list)
			{
				assertTrue(u + " takes over an hour", Double.isNaN(u.hours) || u.hours <= 1);
			}
		}
	}

	@Test
	public void unfinishedQuestsTiedToTheItemComeFirstAsAHint()
	{
		// any upgrade: with no quests done, every quest its item lists shows up front; with all done, none does
		String[] bank = {"Abyssal whip"};
		Prices p = prices();
		Analysis none = engine.analyse(new PlayerState(AccountType.MAIN, levels(75), Combat.PIETY,
			Collections.emptySet()), ids(bank), new int[]{1}, Collections.emptySet(), p);
		Analysis all = engine.analyse(new PlayerState(AccountType.MAIN, levels(75), Combat.PIETY, engine.questNames()),
			ids(bank), new int[]{1}, Collections.emptySet(), p);
		int hints = 0;
		for (List<Upgrade> list : none.upgrades.values())
		{
			for (Upgrade u : list)
			{
				for (int i = 0; i < u.steps.size(); i++)
				{
					Step s = u.steps.get(i);
					if (s.kind == Kind.QUEST)
					{
						hints++;
						assertEquals("quests come first: " + u.steps, Kind.QUEST, u.steps.get(0).kind);
						String quest = s.what.substring(0, s.what.indexOf(" (not done"));
						assertTrue(u.target.name + " lists " + quest, Arrays.asList(u.target.quests).contains(quest));
					}
				}
			}
		}
		assertTrue("some upgrade should carry a quest hint", hints > 0);
		for (List<Upgrade> list : all.upgrades.values())
		{
			for (Upgrade u : list)
			{
				for (Step s : u.steps)
				{
					assertFalse("no hint once every quest is done: " + u.steps, s.kind == Kind.QUEST);
				}
			}
		}
	}

	@Test
	public void setupsShowTheBestOwnedSetPerStyle()
	{
		Analysis a = analyse(AccountType.MAIN, levels(99), Prices.NONE,
			new String[]{"Abyssal whip", "Rune scimitar", "Magic shortbow", "Rune arrow"}, new int[]{1, 1, 1, 100});
		assertEquals(3, a.setups.size());
		Analysis.Setup melee = a.setups.get(0);
		assertEquals("Melee", melee.style);
		assertTrue(melee.items.stream().anyMatch(g -> g.name.equals("Abyssal whip")));
		assertFalse(melee.items.stream().anyMatch(g -> g.name.equals("Rune scimitar")));
		assertTrue(melee.dps > 0);
		assertEquals("Piety", melee.prayer);
	}

	@Test
	public void aThousandItemBankWithPricesIsAnalysedFast()
	{
		int n = Math.min(1000, ds.size());
		int[] ids = new int[n], q = new int[n], all = new int[ds.size()], buy = new int[ds.size()];
		for (int i = 0; i < n; i++)
		{
			ids[i] = ds.at(i * ds.size() / n).id;
			q[i] = 1;
		}
		for (int i = 0; i < ds.size(); i++)
		{
			all[i] = ds.at(i).id;
			buy[i] = ds.at(i).tradeable ? Math.max(1, ds.at(i).alch * 2) : 0;
		}
		Prices p = Prices.of(all, buy, buy);
		for (AccountType mode : new AccountType[]{AccountType.MAIN, AccountType.IRONMAN})
		{
			PlayerState player = new PlayerState(mode, levels(99), Combat.PIETY | Combat.RIGOUR | Combat.AUGURY);
			double ms = medianMs(() -> engine.analyse(player, ids, q, Collections.emptySet(), p));
			System.out.printf("%s: analysis with upgrades of %d items: %.1f ms (median)%n", mode, n, ms);
			assertTrue(mode + " analysis took " + ms + " ms", ms < 50);
		}
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------

	/**
	 * Median of 9 timed runs after 20 warm-up runs (a long session runs warm). One run alone mostly measures whichever
	 * JIT compile or garbage collection lands in it.
	 */
	static double medianMs(Runnable r)
	{
		for (int i = 0; i < 20; i++)
		{
			r.run();
		}
		long[] t = new long[9];
		for (int i = 0; i < t.length; i++)
		{
			long t0 = System.nanoTime();
			r.run();
			t[i] = System.nanoTime() - t0;
		}
		Arrays.sort(t);
		return t[t.length / 2] / 1e6;
	}

	private static PlayerState player(AccountType mode)
	{
		return new PlayerState(mode, levels(99), Combat.PIETY | Combat.RIGOUR | Combat.AUGURY);
	}

	/** A main at 99s holding this many coins (the bank's "Coins" entry). */
	private static Analysis analyseCash(Prices p, String[] bank, int coins)
	{
		int[] ids = new int[bank.length], q = new int[bank.length];
		for (int i = 0; i < bank.length; i++)
		{
			ids[i] = bank[i].equals("Coins") ? Engine.COINS : ids(bank[i])[0];
			q[i] = bank[i].equals("Coins") ? coins : 1;
		}
		return engine.analyse(player(AccountType.MAIN), ids, q, Collections.emptySet(), p, Limits.NONE, Focus.OVERALL);
	}

	/** An upgrade on any of the group's tracks, shown rung or not. */
	private static Upgrade rung(Analysis a, String group, String target)
	{
		StringBuilder sb = new StringBuilder();
		for (Analysis.Track t : a.tracks.getOrDefault(group, Collections.emptyList()))
		{
			for (Upgrade u : t.rungs)
			{
				if (u.target.name.equals(target))
				{
					return u;
				}
			}
			sb.append("\n  ").append(t);
		}
		throw new AssertionError(target + " not on the " + group + " tracks:" + sb);
	}

	private static Analysis analyse(AccountType mode, int[] lv, Prices p, String[] bank, int[] qty)
	{
		return engine.analyse(new PlayerState(mode, lv, Combat.PIETY | Combat.RIGOUR | Combat.AUGURY), ids(bank), qty,
			Collections.emptySet(), p);
	}

	private static int[] levels(int all)
	{
		int[] lv = new int[Skills.NAMES.length];
		Arrays.fill(lv, all);
		return lv;
	}

	/**
	 * Every tradeable at twice its alch value, as the plugin would have a price for every tradeable; the named items (or
	 * recipe materials, by name) at the price given; untradeables unknown.
	 */
	private static Prices prices(Object... nameThenPrice)
	{
		Map<Integer, Integer> gp = new HashMap<>();
		for (int i = 0; i < ds.size(); i++)
		{
			GearItem g = ds.at(i);
			if (g.tradeable)
			{
				gp.put(g.id, Math.max(1, g.alch * 2));
			}
		}
		for (int k = 0; k < nameThenPrice.length; k += 2)
		{
			gp.put(idOf((String) nameThenPrice[k]), (Integer) nameThenPrice[k + 1]);
		}
		int[] ids = new int[gp.size()], buy = new int[gp.size()];
		int n = 0;
		for (Map.Entry<Integer, Integer> e : gp.entrySet())
		{
			ids[n] = e.getKey();
			buy[n++] = e.getValue();
		}
		return Prices.of(ids, buy, buy);
	}

	/** A gear item's id by name, else a recipe material's id by name (materials such as hilts aren't gear items). */
	private static int idOf(String name)
	{
		for (int i = 0; i < ds.size(); i++)
		{
			GearItem it = ds.at(i);
			if (it.name.equals(name) && it.page().equals(name))
			{
				return it.id;
			}
		}
		for (int i = 0; i < ds.size(); i++)
		{
			for (Source s : ds.at(i).sources)
			{
				for (int m = 0; m < s.materials.length; m++)
				{
					if (s.materials[m].equals(name) && s.materialIds[m] > 0)
					{
						return s.materialIds[m];
					}
				}
			}
		}
		throw new AssertionError("no item or material " + name);
	}

	/** Ids by item name, preferring the item whose Wiki page is that name (not a cosmetic or league copy). */
	private static int[] ids(String... names)
	{
		int[] out = new int[names.length];
		for (int n = 0; n < names.length; n++)
		{
			int id = -1;
			for (int i = 0; i < ds.size() && id < 0; i++)
			{
				GearItem it = ds.at(i);
				if (it.name.equals(names[n]) && it.page().equals(names[n]))
				{
					id = it.id;
				}
			}
			assertTrue("no item " + names[n] + " in the dataset", id >= 0);
			out[n] = id;
		}
		return out;
	}

	private static Upgrade find(Analysis a, String group, String target)
	{
		List<Upgrade> list = a.upgrades.getOrDefault(group, Collections.emptyList());
		for (Upgrade u : list)
		{
			if (u.target.name.equals(target))
			{
				return u;
			}
		}
		StringBuilder sb = new StringBuilder();
		list.forEach(u -> sb.append("\n  ").append(u.target.name).append(" | ").append(u.costLabel()).append(" | ")
			.append(u.steps));
		throw new AssertionError(target + " not among the " + group + " upgrades:" + sb);
	}

	private static Step step(Upgrade u, Kind kind)
	{
		for (Step s : u.steps)
		{
			if (s.kind == kind)
			{
				return s;
			}
		}
		throw new AssertionError("no " + kind + " step in " + u.steps);
	}

	private static void assertStep(Upgrade u, Kind kind, String what, long gp)
	{
		List<Step> all = new ArrayList<>(u.steps);
		all.addAll(u.sales);
		for (Step s : all)
		{
			if (s.kind == kind && s.what.startsWith(what))
			{
				assertEquals(s.toString(), gp, s.gp);
				return;
			}
		}
		throw new AssertionError("no " + kind + " " + what + " in " + all);
	}

	private static long received(Upgrade u)
	{
		long r = 0;
		for (Step s : u.sales)
		{
			if (s.gp > 0)
			{
				r += s.gp;
			}
		}
		return r;
	}
}
