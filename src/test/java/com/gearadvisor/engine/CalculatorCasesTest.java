package com.gearadvisor.engine;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Monster;
import com.gearadvisor.data.Slot;
import java.io.IOException;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * Reference cases from the OSRS Wiki DPS calculator's own test suite (github.com/weirdgloop/osrs-dps-calc,
 * src/tests/calc): BasicRolls.test.ts, Prayers.test.ts and the in-game-verified GeneratedTests.test.ts (made with
 * LlemonDuck/wiki-calc-test-caser). Each case is copied with its stated levels, prayer, stance, items (by id) and expected
 * value. Cases that depend on effects this model leaves out (salve amulet, slayer helm, avarice, obsidian set, dragon
 * hunter, blisterwood, wilderness weapons, chaos gauntlets, tomes) are not copied.
 */
public class CalculatorCasesTest
{
	private static final int[] NO_PRAYER = {100, 100, 100, 100, 100, 0};
	private static final int[] PIETY = {120, 123, 100, 100, 100, 0};
	private static final int[] MAX_MELEE = {26382, 21285, 19553, 26219, 26384, 22322, 26386, 22981, 13239, 11773};
	private static final int[] VOID_MELEE = {11665, 21285, 19553, 26219, 13072, 22322, 13073, 8842, 13239, 11773};
	private static final int[] MAX_MAGE = {21018, 21780, 12002, 27275, 21021, 21024, 19544, 13235, 28313};
	private static final int[] VOID_MAGE = {11663, 21780, 12002, 27275, 13072, 13073, 8842, 13235, 28313};

	private static Dataset ds;
	private static Monster demon;

	@BeforeClass
	public static void load() throws IOException
	{
		ds = Dataset.loadBundled();
		demon = ds.monster("Abyssal demon");   // the suite's default test monster; the cases below don't depend on it
		assertNotNull(demon);
	}

	// ---- BasicRolls.test.ts: one skill at 1 or 99, the weapon alone, the default (accurate) stance ------------------

	@Test
	public void whip()
	{
		assertEquals(1752, melee(1, 99, 4151).attackRoll);
		assertEquals(2, melee(99, 1, 4151).maxHit);
		assertEquals(16060, melee(99, 99, 4151).attackRoll);
		assertEquals(24, melee(99, 99, 4151).maxHit);
	}

	@Test
	public void bowOfFaerdhinen()
	{
		assertEquals(2304, ranged(1, 25865).attackRoll);
		assertEquals(3, ranged(1, 25865).maxHit);
		assertEquals(21120, ranged(99, 25865).attackRoll);
		assertEquals(29, ranged(99, 25865).maxHit);
	}

	@Test
	public void tridentOfTheSeas()
	{
		int trident = item("Trident of the seas").id;
		assertEquals(948, magic(1, NO_PRAYER, trident).attackRoll);
		assertEquals(1, magic(1, NO_PRAYER, trident).maxHit);
		assertEquals(8690, magic(99, NO_PRAYER, trident).attackRoll);
		assertEquals(28, magic(99, NO_PRAYER, trident).maxHit);
	}

	// ---- Prayers.test.ts: strength level after prayer ---------------------------------------------------------------

	@Test
	public void burstOfStrengthAndSharpEye()
	{
		assertEquals(11, Dps.meleeStrengthLevel(new Combat(99, 10, 99, 99, 100, 105, 100, 100, 100, 0, true, false)));
		assertEquals(103, Dps.meleeStrengthLevel(new Combat(99, 99, 99, 99, 100, 105, 100, 100, 100, 0, true, false)));
		assertEquals(11, Dps.rangedStrengthLevel(new Combat(99, 99, 10, 99, 100, 100, 105, 105, 100, 0, false, true)));
		assertEquals(103, Dps.rangedStrengthLevel(new Combat(99, 99, 99, 99, 100, 100, 105, 105, 100, 0, false, true)));
	}

	// ---- GeneratedTests.test.ts: in-game max hits -----------------------------------------------------------------

	@Test
	public void osmumtensFang()
	{
		Combat c = levels(118, 118, 99, 99, PIETY);
		assertEquals("max melee", 50, Dps.vs(Dps.Style.MELEE, set(MAX_MELEE), c, demon, Dps.AGGRESSIVE).maxHit);
		assertEquals("void", 47, Dps.vs(Dps.Style.MELEE, set(VOID_MELEE), c, demon, Dps.AGGRESSIVE).maxHit);
	}

	@Test
	public void tumekensShadow()
	{
		Combat c = levels(99, 99, 99, 112, NO_PRAYER);
		assertEquals("max mage", 65, Dps.vs(Dps.Style.MAGIC, set(MAX_MAGE), c, demon).maxHit);
		assertEquals("void", 51, Dps.vs(Dps.Style.MAGIC, set(VOID_MAGE), c, demon).maxHit);
	}

	@Test
	public void boneStaff()
	{
		Combat c = levels(99, 99, 99, 112, NO_PRAYER);
		int[] max = {21018, 21780, 12002, 28796, 21021, 25985, 21024, 19544, 13235, 28313};
		int[] voids = {11663, 21780, 12002, 28796, 13072, 25985, 13073, 8842, 13235, 28313};
		assertEquals("max mage", 53, Dps.vs(Dps.Style.MAGIC, set(max), c, demon).maxHit);
		assertEquals("void", 49, Dps.vs(Dps.Style.MAGIC, set(voids), c, demon).maxHit);
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------

	private static Combat levels(int atk, int str, int rng, int mag, int[] p)
	{
		return new Combat(atk, str, rng, mag, p[0], p[1], p[2], p[3], p[4], p[5], false, false);
	}

	private static Dps.Hit melee(int atk, int str, int weapon)
	{
		return Dps.vs(Dps.Style.MELEE, set(weapon), levels(atk, str, 99, 99, NO_PRAYER), demon, Dps.ACCURATE);
	}

	private static Dps.Hit ranged(int rng, int weapon)
	{
		return Dps.vs(Dps.Style.RANGED, set(weapon), levels(99, 99, rng, 99, NO_PRAYER), demon, Dps.ACCURATE);
	}

	private static Dps.Hit magic(int mag, int[] prayer, int weapon)
	{
		return Dps.vs(Dps.Style.MAGIC, set(weapon), levels(99, 99, 99, mag, prayer), demon);
	}

	private static GearItem[] set(int... ids)
	{
		GearItem[] s = new GearItem[Slot.values().length];
		for (int id : ids)
		{
			GearItem g = byId(id);
			s[(g.slot == Slot.TWO_HANDED ? Slot.WEAPON : g.slot).ordinal()] = g;
		}
		return s;
	}

	private static GearItem byId(int id)
	{
		for (int i = 0; i < ds.size(); i++)
		{
			if (ds.at(i).id == id)
			{
				return ds.at(i);
			}
		}
		throw new AssertionError("no item " + id + " in the dataset");
	}

	private static GearItem item(String name)
	{
		for (int i = 0; i < ds.size(); i++)
		{
			if (ds.at(i).name.equalsIgnoreCase(name) && ds.at(i).page().equalsIgnoreCase(name))
			{
				return ds.at(i);
			}
		}
		throw new AssertionError("no " + name);
	}
}
