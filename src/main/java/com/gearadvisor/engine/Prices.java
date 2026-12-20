package com.gearadvisor.engine;

import java.util.Arrays;

/**
 * Grand Exchange prices for the engine: what buying one costs and what selling one fetches before tax. 0 means
 * unknown. The plugin fills a snapshot on the client thread from RuneLite's Wiki-based item prices.
 */
public final class Prices
{
	public static final Prices NONE = new Prices(new int[0], new int[0], new int[0]);

	private final int[] ids, buy, sell;   // ids sorted ascending

	private Prices(int[] ids, int[] buy, int[] sell)
	{
		this.ids = ids;
		this.buy = buy;
		this.sell = sell;
	}

	/** @param ids item ids, any order; buy and sell are parallel to them */
	public static Prices of(int[] ids, int[] buy, int[] sell)
	{
		Integer[] order = new Integer[ids.length];
		for (int i = 0; i < order.length; i++)
		{
			order[i] = i;
		}
		Arrays.sort(order, (a, b) -> Integer.compare(ids[a], ids[b]));
		int[] i2 = new int[ids.length], b2 = new int[ids.length], s2 = new int[ids.length];
		for (int i = 0; i < order.length; i++)
		{
			i2[i] = ids[order[i]];
			b2[i] = buy[order[i]];
			s2[i] = sell[order[i]];
		}
		return new Prices(i2, b2, s2);
	}

	public int buy(int id)
	{
		int i = Arrays.binarySearch(ids, id);
		return i < 0 ? 0 : buy[i];
	}

	public int sell(int id)
	{
		int i = Arrays.binarySearch(ids, id);
		return i < 0 ? 0 : sell[i];
	}

	public int size()
	{
		return ids.length;
	}

	/** GE tax on selling one item at this price: 2%, rounded down, at most 5m; nothing under 50 gp. */
	public static long tax(long price)
	{
		return price < 50 ? 0 : Math.min(price * 2 / 100, 5_000_000L);
	}
}
