package com.gearadvisor.ui;

import com.gearadvisor.engine.Analysis;
import java.util.Arrays;
import java.util.List;

/**
 * What the bank overlay draws per item id, from one analysis: a tier letter and whether the item could go. Immutable,
 * sorted arrays: published once per analysis and read on every frame while the bank is open, with no allocation.
 */
public final class BankMarks
{
	public static final BankMarks NONE = new BankMarks(new int[0], new byte[0]);
	static final byte SELL = 0x10;
	private static final char[] LETTERS = {0, 'E', 'M', 'L', 'X'};

	private final int[] ids;
	private final byte[] marks;   // low bits: tier (0 none, 1 early … 4 end); SELL bit

	private BankMarks(int[] ids, byte[] marks)
	{
		this.ids = ids;
		this.marks = marks;
	}

	public static BankMarks of(Analysis a)
	{
		int n = 0;
		for (List<Analysis.Owned> l : a.gear.values())
		{
			n += l.size();
		}
		long[] packed = new long[n];   // id << 8 | mark, sorted by id
		int k = 0;
		for (List<Analysis.Owned> l : a.gear.values())
		{
			for (Analysis.Owned o : l)
			{
				packed[k++] = ((long) o.item.id << 8) | tier(o);
			}
		}
		for (Analysis.Suggestion s : a.redundant)
		{
			for (int i = 0; i < k; i++)
			{
				if ((int) (packed[i] >> 8) == s.item.id)
				{
					packed[i] |= SELL;
				}
			}
		}
		Arrays.sort(packed, 0, k);
		int[] ids = new int[k];
		byte[] marks = new byte[k];
		int m = 0;
		for (int i = 0; i < k; i++)
		{
			int id = (int) (packed[i] >> 8);
			if (m > 0 && ids[m - 1] == id)
			{
				marks[m - 1] |= (byte) packed[i];
				continue;
			}
			ids[m] = id;
			marks[m++] = (byte) packed[i];
		}
		return new BankMarks(Arrays.copyOf(ids, m), Arrays.copyOf(marks, m));
	}

	private static int tier(Analysis.Owned o)
	{
		if (o.tier == null || o.tier.tier == null)
		{
			return 0;
		}
		switch (o.tier.tier)
		{
			case "early":
				return 1;
			case "mid":
				return 2;
			case "late":
				return 3;
			case "end":
				return 4;
			default:
				return 0;
		}
	}

	/** The tier letter (E, M, L, X) or 0 when none. */
	public char letter(int id)
	{
		int i = Arrays.binarySearch(ids, id);
		return i < 0 ? 0 : LETTERS[marks[i] & 0x0F];
	}

	public boolean sell(int id)
	{
		int i = Arrays.binarySearch(ids, id);
		return i >= 0 && (marks[i] & SELL) != 0;
	}

	public int size()
	{
		return ids.length;
	}
}
