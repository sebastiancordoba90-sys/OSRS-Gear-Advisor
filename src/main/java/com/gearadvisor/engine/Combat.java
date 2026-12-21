package com.gearadvisor.engine;

import com.gearadvisor.data.Skills;

/**
 * The assumed fighting setup the DPS model uses with your real levels: a boosting potion and the best offensive prayer
 * you have for each style. The same setup is used before and after an upgrade, so gains compare gear, not setups.
 * <ul>
 * <li>Melee: super combat potion (+15% +5), Piety, Chivalry or the best reflexes and strength prayers.</li>
 * <li>Ranged: ranging potion (+10% +4), Rigour, Deadeye or the best eye prayer.</li>
 * <li>Magic: magic potion (+4), Augury, Mystic Vigour or the best mystic prayer.</li>
 * </ul>
 * Prayer multipliers are [n / 100] factors, truncated, as in the OSRS Wiki DPS calculator.
 */
public final class Combat
{
	/** Bits of PlayerState.unlocks. */
	public static final int PIETY = 1, RIGOUR = 2, AUGURY = 4, DEADEYE = 8, MYSTIC_VIGOUR = 16;

	final int attack, strength, ranged, magic;       // boosted levels
	final int meleeAcc, meleeStr;                     // prayer factors, out of 100
	final boolean burst;                              // Burst of Strength: +1 at strength 20 or less
	final int rangedAcc, rangedStr;
	final boolean sharpEye;
	final int magicAcc, magicDmg;                     // magicDmg in tenths of a percent (Augury 40 = +4%)
	final String meleePrayer, rangedPrayer, magicPrayer;
	/** On a slayer task: a black mask or slayer helmet counts. */
	boolean onTask;
	/** What the style fights with ({@link Focus.Weapon#ANY}: the best of each). */
	Focus.Weapon weapon = Focus.Weapon.ANY;
	/** Ancient Magicks open: Desert Treasure I done, or quests unknown. */
	boolean ancients = true;
	/** Kourend &amp; Kebos elite diary done, or diaries unknown: any boots in the Karuulm Slayer Dungeon. */
	boolean bareFloor = true;

	/**
	 * Fixed boosted levels and prayer factors, as a calculator test case states them (e.g. 118 attack and strength with
	 * Piety's 120/123); no potion is applied on top.
	 */
	Combat(int attack, int strength, int ranged, int magic, int meleeAcc, int meleeStr, int rangedAcc, int rangedStr,
		int magicAcc, int magicDmg, boolean burst, boolean sharpEye)
	{
		this.attack = attack;
		this.strength = strength;
		this.ranged = ranged;
		this.magic = magic;
		this.meleeAcc = meleeAcc;
		this.meleeStr = meleeStr;
		this.rangedAcc = rangedAcc;
		this.rangedStr = rangedStr;
		this.magicAcc = magicAcc;
		this.magicDmg = magicDmg;
		this.burst = burst;
		this.sharpEye = sharpEye;
		meleePrayer = rangedPrayer = magicPrayer = "as stated";
	}

	Combat(PlayerState p)
	{
		int att = p.level(Skills.index("Attack")), str = p.level(Skills.index("Strength"));
		int def = p.level(Skills.index("Defence")), rng = p.level(Skills.index("Ranged"));
		int mag = p.level(Skills.index("Magic")), pray = p.level(Skills.index("Prayer"));
		int unlocks = p.unlocks;
		ancients = p.questsDone == null || p.questsDone.contains("Desert Treasure I");
		bareFloor = p.diariesDone == null || p.diariesDone.contains("Kourend & Kebos Elite");

		attack = att + att * 15 / 100 + 5;
		strength = str + str * 15 / 100 + 5;
		ranged = rng + rng * 10 / 100 + 4;
		magic = mag + 4;

		if (pray >= 70 && def >= 70 && (unlocks & PIETY) != 0)
		{
			meleeAcc = 120;
			meleeStr = 123;
			burst = false;
			meleePrayer = "Piety";
		}
		else if (pray >= 60 && def >= 65 && (unlocks & PIETY) != 0)
		{
			meleeAcc = 115;
			meleeStr = 118;
			burst = false;
			meleePrayer = "Chivalry";
		}
		else
		{
			meleeAcc = pray >= 34 ? 115 : pray >= 16 ? 110 : pray >= 7 ? 105 : 100;
			meleeStr = pray >= 31 ? 115 : pray >= 13 ? 110 : pray >= 4 ? 105 : 100;
			burst = pray >= 4 && pray < 13;
			meleePrayer = pray >= 31 ? "Ultimate Strength" : pray >= 13 ? "Superhuman Strength"
				: pray >= 4 ? "Burst of Strength" : "no prayer";
		}

		if (pray >= 74 && def >= 70 && (unlocks & RIGOUR) != 0)
		{
			rangedAcc = 120;
			rangedStr = 123;
			rangedPrayer = "Rigour";
		}
		else if (pray >= 62 && (unlocks & DEADEYE) != 0)
		{
			rangedAcc = rangedStr = 118;
			rangedPrayer = "Deadeye";
		}
		else
		{
			rangedAcc = rangedStr = pray >= 44 ? 115 : pray >= 26 ? 110 : pray >= 8 ? 105 : 100;
			rangedPrayer = pray >= 44 ? "Eagle Eye" : pray >= 26 ? "Hawk Eye" : pray >= 8 ? "Sharp Eye" : "no prayer";
		}
		sharpEye = pray >= 8 && pray < 26 && rangedAcc == 105;

		if (pray >= 77 && def >= 70 && (unlocks & AUGURY) != 0)
		{
			magicAcc = 125;
			magicDmg = 40;
			magicPrayer = "Augury";
		}
		else if (pray >= 63 && (unlocks & MYSTIC_VIGOUR) != 0)
		{
			magicAcc = 118;
			magicDmg = 30;
			magicPrayer = "Mystic Vigour";
		}
		else
		{
			magicAcc = pray >= 45 ? 115 : pray >= 27 ? 110 : pray >= 9 ? 105 : 100;
			magicDmg = pray >= 45 ? 20 : pray >= 27 ? 10 : 0;
			magicPrayer = pray >= 45 ? "Mystic Might" : pray >= 27 ? "Mystic Lore" : pray >= 9 ? "Mystic Will"
				: "no prayer";
		}
	}
}
