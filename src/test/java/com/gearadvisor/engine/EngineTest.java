package com.gearadvisor.engine;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Skills;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * Fixture banks against the bundled dataset (early, mid, late and skiller; main and every ironman mode) and the
 * redundancy rules on synthetic items. Expected results are what an experienced player would say.
 */
public class EngineTest
{
	private static Dataset ds;
	private static Engine engine;

	private static final String[] EARLY = {"Iron scimitar", "Rune scimitar", "Staff of fire", "Bronze pickaxe",
		"Rune pickaxe", "Rune platebody", "Amulet of strength"};
	private static final String[] MID = {"Abyssal whip", "Rune scimitar", "Dragon scimitar", "Dragon dagger",
		"Dragon defender", "Rune defender", "Fire cape", "Obsidian cape", "Rune platebody", "Bandos chestplate",
		"Proselyte hauberk", "Dragon longsword", "Mystic fire staff", "Staff of fire", "Smoke battlestaff",
		"Black d'hide body", "Karil's leathertop", "Magic shortbow", "Rune crossbow", "Amulet of glory",
		"Amulet of fury", "Barrows gloves", "Dragon boots", "Climbing boots", "Slayer helmet", "Void knight top",
		"Elite void top"};
	private static final Set<String> MID_REDUNDANT = Set.of("Obsidian cape", "Dragon scimitar", "Rune scimitar",
		"Staff of fire", "Rune defender", "Black d'hide body", "Rune platebody", "Climbing boots");
	private static final String[] SKILLER = {"Bronze pickaxe", "Rune pickaxe", "Dragon pickaxe", "Infernal pickaxe",
		"Crystal pickaxe", "Prospector helmet", "Golden prospector helmet", "Bronze axe", "Dragon axe"};

	@BeforeClass
	public static void load() throws IOException
	{
		ds = Dataset.loadBundled();
		engine = new Engine(ds);
	}

	// ---- fixture banks ---------------------------------------------------------------------------------------------

	@Test
	public void earlyMain()
	{
		int[] lv = levels(40);
		assertEquals(Set.of("Iron scimitar"), names(analyse(AccountType.MAIN, lv, EARLY).redundant));   // rune pickaxe: Mining 41
		lv[Skills.index("Mining")] = 41;
		Analysis a = analyse(AccountType.MAIN, lv, EARLY);
		assertEquals(Set.of("Iron scimitar", "Bronze pickaxe"), names(a.redundant));
		a.redundant.forEach(s -> assertEquals(Disposal.SELL_GE, s.disposal));
		assertEquals("Rune scimitar", find(a.redundant, "Iron scimitar").beatenBy.get(0).name);

		TierTag scim = owned(a, "Rune scimitar").tier;
		assertEquals("early", scim.tier);
		assertFalse(scim.estimated);
		assertTrue(scim.toString().startsWith("Melee (slash) · Weapon · Early "));
		assertEquals("Mining · Tool", owned(a, "Rune pickaxe").tier.purpose);
	}

	@Test
	public void midMain()
	{
		Analysis a = analyse(AccountType.MAIN, levels(75), MID);
		assertEquals(MID_REDUNDANT, names(a.redundant));
		assertEquals("Abyssal whip is better for Melee (slash) · Weapon", find(a.redundant, "Rune scimitar").reason());
		assertEquals(Disposal.DROP_OR_STORE, find(a.redundant, "Rune defender").disposal);   // untradeable
		assertEquals(Disposal.SELL_GE, find(a.redundant, "Rune platebody").disposal);
		assertEquals("mid", owned(a, "Abyssal whip").tier.tier);
	}

	@Test
	public void midBankKeepsItemsWithAJobOfTheirOwn()
	{
		Set<String> redundant = names(analyse(AccountType.MAIN, levels(75), MID).redundant);
		for (String kept : List.of(
			"Dragon dagger",       // special attack
			"Dragon longsword",    // stab: the whip only slashes
			"Proselyte hauberk",   // prayer bonus
			"Void knight top",     // set effect (elite void shares the tag but has no better stats)
			"Amulet of glory",     // teleports: fury has better stats but no teleport
			"Smoke battlestaff",   // air and fire runes: the mystic fire staff saves only fire
			"Magic shortbow",      // a bow is never replaced by a crossbow
			"Slayer helmet"))      // task bonus
		{
			assertFalse(kept + " should be kept", redundant.contains(kept));
		}
	}

	@Test
	public void everyIronmanModeGetsTheSameVerdictsButAnotherWayToDispose()
	{
		for (AccountType mode : AccountType.values())
		{
			Analysis a = analyse(mode, levels(75), MID);
			assertEquals(mode.toString(), MID_REDUNDANT, names(a.redundant));
			Disposal tradeable = !mode.ironman() ? Disposal.SELL_GE : mode.group() ? Disposal.GIVE_TO_GROUP
				: Disposal.ALCH_OR_SHOP;
			assertEquals(mode.toString(), tradeable, find(a.redundant, "Rune scimitar").disposal);
			assertEquals(mode.toString(), Disposal.DROP_OR_STORE, find(a.redundant, "Rune defender").disposal);
		}
	}

	@Test
	public void lateGameNeedsTheLevelsToWearTheUpgrade()
	{
		String[] bank = {"Bandos chestplate", "Torva platebody", "Dragon defender", "Avernic defender",
			"Abyssal whip", "Abyssal tentacle"};
		Analysis wearable = analyse(AccountType.MAIN, levels(85), bank);
		assertEquals(Set.of("Bandos chestplate", "Dragon defender", "Abyssal whip"), names(wearable.redundant));

		int[] lv = levels(85);
		lv[Skills.index("Defence")] = 70;   // Torva needs 80 Defence; the Avernic defender needs 70
		Analysis lowDefence = analyse(AccountType.MAIN, lv, bank);
		assertEquals(Set.of("Dragon defender", "Abyssal whip"), names(lowDefence.redundant));
	}

	@Test
	public void attackLevelDecidesWhichWeaponReplacesTheScimitar()
	{
		int[] lv = levels(60);   // whip needs 70 Attack, dragon scimitar 60
		Analysis a = analyse(AccountType.MAIN, lv, "Abyssal whip", "Dragon scimitar", "Rune scimitar");
		assertEquals(Set.of("Rune scimitar"), names(a.redundant));
		assertEquals("Dragon scimitar", find(a.redundant, "Rune scimitar").beatenBy.get(0).name);
	}

	@Test
	public void skillerTools()
	{
		int[] lv = levels(99);
		Analysis a = analyse(AccountType.MAIN, lv, SKILLER);
		// the crystal pickaxe uses charges, so it never retires the infernal one; the infernal one retires the dragon
		assertEquals(Set.of("Bronze pickaxe", "Rune pickaxe", "Dragon pickaxe", "Bronze axe"), names(a.redundant));
		assertEquals("Infernal pickaxe", find(a.redundant, "Dragon pickaxe").beatenBy.get(0).name);
		assertTrue(a.kept.isEmpty());
		assertEquals("Mining · Tool", owned(a, "Crystal pickaxe").tier.purpose);
		assertEquals(owned(a, "Crystal pickaxe").tier.of, owned(a, "Crystal pickaxe").tier.rank);   // top of its ladder
	}

	@Test
	public void anItemStillNeededToBuildSomethingBetterIsKept()
	{
		Analysis a = analyse(AccountType.MAIN, levels(99), "Dragon pickaxe", "Infernal pickaxe");
		assertTrue(a.redundant.isEmpty());
		Analysis.Suggestion kept = find(a.kept, "Dragon pickaxe");
		assertEquals("Used to make Crystal pickaxe", kept.keptBecause);
	}

	@Test
	public void nothingIsCalledRedundantUntilLevelsAreKnown()
	{
		Analysis a = engine.analyse(PlayerState.unknown(AccountType.MAIN), ids(MID), ones(MID.length),
			Collections.emptySet());
		assertTrue(a.redundant.isEmpty());
		assertNotNull(owned(a, "Abyssal whip").tier);   // tags don't need levels
	}

	@Test
	public void keptItemsAreNeverSuggested()
	{
		Analysis a = engine.analyse(new PlayerState(AccountType.MAIN, levels(75)), ids(MID), ones(MID.length),
			Set.of("Rune scimitar"));
		assertFalse(names(a.redundant).contains("Rune scimitar"));
		assertTrue(names(a.redundant).contains("Dragon scimitar"));
	}

	@Test
	public void accountTypeFromTheGame()
	{
		assertEquals(AccountType.MAIN, AccountType.fromVarbit(0));
		assertEquals(AccountType.ULTIMATE, AccountType.fromVarbit(2));
		assertEquals(AccountType.HARDCORE_GROUP, AccountType.fromVarbit(5));
		assertEquals(AccountType.MAIN, AccountType.fromVarbit(-1));   // not logged in yet
		assertFalse(AccountType.ULTIMATE.hasBank());
		assertTrue(AccountType.UNRANKED_GROUP.group());
	}

	// ---- rules on synthetic items ----------------------------------------------------------------------------------

	private static final String ITEM = "{\"id\":%d,\"name\":\"%s\",\"slot\":\"%s\",\"atk\":[0,%d,0,0,0],"
		+ "\"def\":[0,0,0,0,0],\"str\":%d,\"rstr\":0,\"mdmg\":0.0,\"prayer\":0,\"speed\":%d,\"style\":\"Slash Sword\","
		+ "\"tradeable\":true,\"members\":true%s}";

	private static Engine synthetic(String... items) throws IOException
	{
		String json = "{\"version\":2,\"items\":[" + String.join(",", items) + "]}";
		return new Engine(Dataset.read(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
	}

	private static Set<String> redundant(Engine en, int... ids)
	{
		int[] q = new int[ids.length];
		Arrays.fill(q, 1);
		return names(en.analyse(new PlayerState(AccountType.MAIN, levels(99)), ids, q, Collections.emptySet()).redundant);
	}

	@Test
	public void aTwoHandedWeaponNeverReplacesAOneHandedOne() throws IOException
	{
		Engine en = synthetic(String.format(ITEM, 1, "Sword", "weapon", 50, 50, 4, ""),
			String.format(ITEM, 2, "Greatsword", "2h", 90, 90, 4, ""));
		assertEquals(Collections.emptySet(), redundant(en, 1, 2));
	}

	@Test
	public void aSlowerWeaponNeedsADpsModelNotJustStats() throws IOException
	{
		Engine en = synthetic(String.format(ITEM, 1, "Quick", "weapon", 50, 50, 4, ""),
			String.format(ITEM, 2, "Slow", "weapon", 70, 70, 6, ""),
			String.format(ITEM, 3, "Better", "weapon", 60, 60, 4, ""));
		assertEquals(Set.of("Quick"), redundant(en, 1, 2, 3));
	}

	@Test
	public void equalItemsAreNotRedundant() throws IOException
	{
		Engine en = synthetic(String.format(ITEM, 1, "Sword", "weapon", 50, 50, 4, ""),
			String.format(ITEM, 2, "Sword (or)", "weapon", 50, 50, 4, ""));
		assertEquals(Collections.emptySet(), redundant(en, 1, 2));
	}

	@Test
	public void curatedTagsProtectAndChargesDoNotReplace() throws IOException
	{
		Engine en = synthetic(String.format(ITEM, 1, "Set sword", "weapon", 50, 50, 4, ",\"tags\":[\"void-set\"]"),
			String.format(ITEM, 2, "Plain sword", "weapon", 40, 40, 4, ""),
			String.format(ITEM, 3, "Charged sword", "weapon", 90, 90, 4, ",\"tags\":[\"charged\"]"),
			String.format(ITEM, 4, "Elite set sword", "weapon", 60, 60, 4, ",\"tags\":[\"void-set\"]"));
		// the set sword is beaten only by the elite one (same tag); the plain one by the set swords, never the charged
		assertEquals(Set.of("Set sword", "Plain sword"), redundant(en, 1, 2, 3, 4));
		assertEquals(Collections.emptySet(), redundant(en, 2, 3));
	}

	// ---- budget ----------------------------------------------------------------------------------------------------

	@Test
	public void aThousandItemBankIsAnalysedFast()
	{
		int n = Math.min(1000, ds.size());
		int[] ids = new int[n], q = new int[n];
		for (int i = 0; i < n; i++)
		{
			ids[i] = ds.at(i * ds.size() / n).id;
			q[i] = 1;
		}
		PlayerState p = new PlayerState(AccountType.MAIN, levels(99));
		for (int i = 0; i < 5; i++)
		{
			engine.analyse(p, ids, q, Collections.emptySet());   // warm up the JIT, as a long session would
		}
		long t0 = System.nanoTime();
		Analysis a = engine.analyse(p, ids, q, Collections.emptySet());
		long ms = (System.nanoTime() - t0) / 1_000_000;
		System.out.println("Analysis of " + a.gearCount() + " items: " + ms + " ms, " + a.redundant.size()
			+ " redundant");
		assertTrue("analysis took " + ms + " ms", ms < 50);
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------

	private static Analysis analyse(AccountType mode, int[] lv, String... bank)
	{
		return engine.analyse(new PlayerState(mode, lv), ids(bank), ones(bank.length), Collections.emptySet());
	}

	private static int[] levels(int all)
	{
		int[] lv = new int[Skills.NAMES.length];
		Arrays.fill(lv, all);
		return lv;
	}

	private static int[] ones(int n)
	{
		int[] q = new int[n];
		Arrays.fill(q, 1);
		return q;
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

	private static Set<String> names(List<Analysis.Suggestion> list)
	{
		return list.stream().map(s -> s.item.name).collect(Collectors.toCollection(TreeSet::new));
	}

	private static Analysis.Suggestion find(List<Analysis.Suggestion> list, String name)
	{
		Analysis.Suggestion s = list.stream().filter(x -> x.item.name.equals(name)).findFirst().orElse(null);
		assertNotNull(name + " not listed in " + list, s);
		return s;
	}

	private static Analysis.Owned owned(Analysis a, String name)
	{
		for (List<Analysis.Owned> l : a.gear.values())
		{
			for (Analysis.Owned o : l)
			{
				if (o.item.name.equals(name))
				{
					return o;
				}
			}
		}
		assertNull(name + " not owned", name);
		return null;
	}
}
