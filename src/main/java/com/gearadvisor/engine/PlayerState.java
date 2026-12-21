package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Skills;
import java.util.Arrays;
import java.util.Set;

/**
 * Who you are, as far as gear goes: account mode, real skill levels, prayer unlocks and finished quests. An immutable
 * snapshot; no game access.
 */
public final class PlayerState
{
	public final AccountType account;
	private final byte[] levels;   // Skills.NAMES order; null until the game has sent your stats
	/** Combat.PIETY, RIGOUR, AUGURY, DEADEYE, MYSTIC_VIGOUR bits: prayers you have unlocked. */
	public final int unlocks;
	/** Names of quests you have finished, as the Wiki names them; null when not known (then no quest hints). */
	public final Set<String> questsDone;
	/** Achievement diary tiers you have done, as "Kourend & Kebos Elite"; null when not known (then none is held back). */
	public final Set<String> diariesDone;

	public PlayerState(AccountType account, int[] levels)
	{
		this(account, levels, 0);
	}

	public PlayerState(AccountType account, int[] levels, int unlocks)
	{
		this(account, levels, unlocks, null);
	}

	public PlayerState(AccountType account, int[] levels, int unlocks, Set<String> questsDone)
	{
		this(account, levels, unlocks, questsDone, null);
	}

	public PlayerState(AccountType account, int[] levels, int unlocks, Set<String> questsDone, Set<String> diariesDone)
	{
		this.account = account;
		this.unlocks = unlocks;
		this.questsDone = questsDone;
		this.diariesDone = diariesDone;
		if (levels == null)
		{
			this.levels = null;
			return;
		}
		this.levels = new byte[Skills.NAMES.length];
		for (int i = 0; i < this.levels.length && i < levels.length; i++)
		{
			this.levels[i] = (byte) Math.max(0, Math.min(levels[i], 127));
		}
	}

	/** Levels not known yet (logged out, or stats not sent): nothing is called redundant until they are. */
	public static PlayerState unknown(AccountType account)
	{
		return new PlayerState(account, null);
	}

	public boolean levelsKnown()
	{
		return levels != null;
	}

	public int level(int skill)
	{
		return levels == null ? 0 : levels[skill];
	}

	/** Whether you meet every skill requirement to wear the item. False while levels are unknown. */
	/** True unless the item is a diary reward from a tier you haven't done (Rada's blessing 4 needs the elite). */
	public boolean diaryDone(GearItem item)
	{
		String d = diariesDone == null ? null : item.diary();
		return d == null || diariesDone.contains(d);
	}

	public boolean canWear(GearItem item)
	{
		if (levels == null || !diaryDone(item))
		{
			return false;
		}
		for (int i = 0; i < item.reqSkills.length; i++)
		{
			if (levels[item.reqSkills[i]] < item.reqLevels[i])
			{
				return false;
			}
		}
		return true;
	}

	@Override
	public String toString()
	{
		return account + " " + (levels == null ? "(levels unknown)" : Arrays.toString(levels));
	}
}
