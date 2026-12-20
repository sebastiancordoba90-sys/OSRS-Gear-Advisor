package com.gearadvisor.engine;

import java.util.Arrays;

/**
 * Grand Exchange prices for the engine: what buying one costs and what selling one fetches before tax. 0 means
 * unknown. The plugin fills a snapshot on the client thread from RuneLite's Wiki-based item prices.
 */
public final class Prices
{
	public static final Prices NONE = new Prices(new int[0], new int[0], new int[0], null);
	/** Under this many sold a day, or fewer than you'd sell, a sale is marked slow. */
	static final int SLOW_VOLUME = 20;

	private final int[] ids, buy, sell;   // ids sorted ascending
	private final int[] volume;           // items traded per day, parallel; null when not known

	private Prices(int[] ids, int[] buy, int[] sell, int[] volume)
	{
		this.ids = ids;
		this.buy = buy;
		this.sell = sell;
		this.volume = volume;
	}

	/** @param ids item ids, any order; buy and sell are parallel to them */
	public static Prices of(int[] ids, int[] buy, int[] sell)
	{
		return of(ids, buy, sell, null);
	}

	/** @param volume items traded per day, parallel to ids, -1 where unknown; or null */
	public static Prices of(int[] ids, int[] buy, int[] sell, int[] volume)
	{
		Integer[] order = new Integer[ids.length];
		for (int i = 0; i < order.length; i++)
		{
			order[i] = i;
		}
		Arrays.sort(order, (a, b) -> Integer.compare(ids[a], ids[b]));
		int[] i2 = new int[ids.length], b2 = new int[ids.length], s2 = new int[ids.length];
		int[] v2 = volume == null ? null : new int[ids.length];
		for (int i = 0; i < order.length; i++)
		{
			i2[i] = ids[order[i]];
			b2[i] = buy[order[i]];
			s2[i] = sell[order[i]];
			if (v2 != null)
			{
				v2[i] = volume[order[i]];
			}
		}
		return new Prices(i2, b2, s2, v2);
	}

	/**
	 * These prices with live ones laid over them: an item the live feed prices takes its buy, sell and volume from it;
	 * the rest keep these. Live may be null or empty.
	 */
	public Prices withLive(Prices live)
	{
		if (live == null || live.ids.length == 0)
		{
			return this;
		}
		int n = ids.length;
		int[] b = buy.clone(), s = sell.clone(), v = new int[n];
		Arrays.fill(v, -1);
		for (int i = 0; i < n; i++)
		{
			int j = Arrays.binarySearch(live.ids, ids[i]);
			if (j >= 0)
			{
				if (live.buy[j] > 0)
				{
					b[i] = live.buy[j];
				}
				if (live.sell[j] > 0)
				{
					s[i] = live.sell[j];
				}
				v[i] = live.volume == null ? -1 : live.volume[j];
			}
		}
		return new Prices(ids, b, s, v);
	}

	/** Items traded per day, or -1 when not known (always, without live prices). */
	public int volume(int id)
	{
		int i = volume == null ? -1 : Arrays.binarySearch(ids, id);
		return i < 0 ? -1 : volume[i];
	}

	/** Whether selling this many would be slow: the daily volume is known and small, or below the amount. */
	boolean slowToSell(int id, long qty)
	{
		int v = volume(id);
		return v >= 0 && (v < SLOW_VOLUME || v < qty);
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
