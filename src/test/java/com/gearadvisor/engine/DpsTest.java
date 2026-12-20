package com.gearadvisor.engine;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Monster;
import com.gearadvisor.data.Skills;
import com.gearadvisor.data.Slot;
import java.io.IOException;
import java.util.Arrays;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * The DPS model against cases worked by hand with the OSRS Wiki DPS calculator's formulas (weirdgloop/osrs-dps-calc:
 * truncated prayer factors, max hit trunc((eff*(bonus+64)+320)/640), hit chance 1-(d+2)/(2(a+1))).
 */
public class DpsTest
{
	private static Dataset ds;

	@BeforeClass
	public static void load() throws IOException
	{
		ds = Dataset.loadBundled();
	}

	private static Combat combat(int all, int prayer, int unlocks)
	{
		int[] lv = new int[Skills.NAMES.length];
		Arrays.fill(lv, all);
		lv[Skills.index("Prayer")] = prayer;
		return new Combat(new PlayerState(AccountType.MAIN, lv, unlocks));
	}

	private static GearItem item(String name)
	{
		for (int i = 0; i < ds.size(); i++)
		{
			if (ds.at(i).name.equals(name) && ds.at(i).page().equals(name))
			{
				return ds.at(i);
			}
		}
		throw new AssertionError("no " + name);
	}

	private static GearItem[] set(String... names)
	{
		GearItem[] s = new GearItem[Slot.values().length];
		for (String n : names)
		{
			GearItem g = item(n);
			s[(g.slot == Slot.TWO_HANDED ? Slot.WEAPON : g.slot).ordinal()] = g;
		}
		return s;
	}

	@Test
	public void whipAgainstAHillGiantByHand()
	{
		// 99 attack/strength + super combat = 118, no prayer. Accurate: eff atk 118+8+3 = 129, eff str 118+8 = 126.
		// Attack roll 129 * (82+64) = 18834; defence roll (26+9) * 64 = 2240; max (126*146+320)/640 = 29.
		// Accuracy 1 - 2242/(2*18835) = 0.940483; DPS 0.940483 * 14.5 / 2.4 = 5.6821
		Monster giant = ds.monster("Hill Giant");
		assertNotNull(giant);
		Dps.Hit h = Dps.vs(Dps.Style.MELEE, set("Abyssal whip"), combat(99, 1, 0), giant);
		assertEquals(29, h.maxHit);
		assertEquals(18834, h.attackRoll);
		assertEquals(2240, h.defenceRoll);
		assertEquals(5.6821, h.dps, 0.0005);
	}

	@Test
	public void pietyAndStrengthBonusRaiseTheMaxHit()
	{
		// 118 * 123/100 = 145. The whip has no aggressive stance; against a low-defence giant controlled (+1) wins:
		// 145+8+1 = 154. Whip + Bandos tassets (str 2) + Barrows gloves (str 12) = str 96: (154*160+320)/640 = 39
		Dps.Hit h = Dps.vs(Dps.Style.MELEE, set("Abyssal whip", "Bandos tassets", "Barrows gloves"),
			combat(99, 99, Combat.PIETY), ds.monster("Hill Giant"));
		assertEquals(39, h.maxHit);
		// without Piety unlocked: Ultimate Strength, 118 * 115/100 = 135, +9 = 144: (144*160+320)/640 = 36
		assertEquals(36, Dps.vs(Dps.Style.MELEE, set("Abyssal whip", "Bandos tassets", "Barrows gloves"),
			combat(99, 99, 0), ds.monster("Hill Giant")).maxHit);
	}

	@Test
	public void poweredStavesUseTheirBuiltInSpell()
	{
		// 99 magic + magic potion = 103: trident of the seas 103/3 - 5 = 29, swamp 32, shadow 35, sang 34
		assertEquals(29, Dps.builtIn("Trident of the seas", 103));
		assertEquals(32, Dps.builtIn("Trident of the swamp", 103));
		assertEquals(35, Dps.builtIn("Tumeken's shadow", 103));
		assertEquals(34, Dps.builtIn("Sanguinesti staff", 103));
		assertEquals(0, Dps.builtIn("Some new staff", 103));
		// Mystic Might adds 2% damage: 29 + trunc(29*20/1000) = 29
		Dps.Hit h = Dps.vs(Dps.Style.MAGIC, set("Trident of the Seas"), combat(99, 45, 0), ds.monster("Hill Giant"));
		assertEquals(29, h.maxHit);
		assertEquals(4, h.speed);
	}

	@Test
	public void autocastStavesCastTheBestStandardSpell()
	{
		// magic 60 + 4 = 64: Wind Wave (level 62, max 17) beats Fire Blast (16); 5-tick casts
		Dps.Hit h = Dps.vs(Dps.Style.MAGIC, set("Staff of fire"), combat(60, 1, 0), ds.monster("Abyssal demon"));
		assertEquals(17, h.maxHit);
		assertEquals(5, h.speed);
		// a Hill Giant is 25% weak to earth: Earth Blast (15) + 25% (3) and 25% more accuracy beat Wind Wave
		assertEquals("earth", ds.monster("Hill Giant").weakness());
		assertEquals(18, Dps.vs(Dps.Style.MAGIC, set("Staff of fire"), combat(60, 1, 0), ds.monster("Hill Giant")).maxHit);
		assertEquals(0, Dps.vs(Dps.Style.MAGIC, set("Abyssal whip"), combat(99, 1, 0), ds.monster("Hill Giant")).dps,
			0);
	}

	@Test
	public void rangedAmmoMustFitTheWeapon()
	{
		GearItem crossbow = item("Rune crossbow"), bow = item("Magic shortbow");
		assertTrue(Dps.firesAmmo(crossbow, item("Runite bolts")));
		assertFalse(Dps.firesAmmo(crossbow, item("Rune arrow")));
		assertTrue(Dps.firesAmmo(bow, item("Rune arrow")));
		assertFalse(Dps.firesAmmo(item("Bow of Faerdhinen"), item("Rune arrow")));
		Monster giant = ds.monster("Hill Giant");
		Combat c = combat(99, 1, 0);
		double withBolts = Dps.vs(Dps.Style.RANGED, set("Rune crossbow", "Runite bolts"), c, giant).dps;
		double withArrows = Dps.vs(Dps.Style.RANGED, set("Rune crossbow", "Rune arrow"), c, giant).dps;
		assertTrue(withBolts > withArrows);
		// rapid is one tick faster than the listed speed
		assertEquals(crossbow.speed - 1, Dps.vs(Dps.Style.RANGED, set("Rune crossbow", "Runite bolts"), c, giant).speed);
	}

	@Test
	public void bowsFireArrowsUpToTheirTier()
	{
		assertTrue(Dps.firesAmmo(item("Shortbow"), item("Iron arrow")));
		assertFalse(Dps.firesAmmo(item("Shortbow"), item("Steel arrow")));
		assertTrue(Dps.firesAmmo(item("Maple shortbow"), item("Adamant arrow")));
		assertFalse(Dps.firesAmmo(item("Maple shortbow"), item("Rune arrow")));
		assertTrue(Dps.firesAmmo(item("Yew longbow"), item("Rune arrow")));
		assertFalse(Dps.firesAmmo(item("Yew longbow"), item("Amethyst arrow")));
		assertTrue(Dps.firesAmmo(item("Magic shortbow"), item("Amethyst arrow")));
		assertFalse(Dps.firesAmmo(item("Magic shortbow"), item("Dragon arrow")));
		assertTrue(Dps.firesAmmo(item("Dark bow"), item("Dragon arrow")));
	}

	@Test
	public void hitChanceMatchesTheCalculatorIncludingNegativeRolls()
	{
		assertEquals(1 - 2242.0 / (2 * 18835), Dps.accuracy(18834, 2240), 1e-12);
		assertEquals(100.0 / (2 * 201), Dps.accuracy(100, 200), 1e-12);
		assertEquals(0, Dps.accuracy(-50, 100), 0);
	}

	@Test
	public void voidBoostsOnlyTheStyleOfItsHelm()
	{
		Monster giant = ds.monster("Hill Giant");
		Combat c = combat(99, 1, 0);
		String[] melee = {"Abyssal whip", "Void knight top", "Void knight robe", "Void knight gloves", "Void melee helm"};
		String[] ranger = {"Abyssal whip", "Void knight top", "Void knight robe", "Void knight gloves", "Void ranger helm"};
		assertTrue(Dps.vs(Dps.Style.MELEE, set(melee), c, giant).maxHit > Dps.vs(Dps.Style.MELEE, set(ranger), c, giant).maxHit);
	}
}
