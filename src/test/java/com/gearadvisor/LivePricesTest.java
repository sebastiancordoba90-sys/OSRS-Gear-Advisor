package com.gearadvisor;

import com.gearadvisor.engine.Prices;
import com.google.gson.Gson;
import java.io.IOException;
import java.io.StringReader;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

/** The live price feed's parsing, on recorded responses in the Wiki API's shape (no network). */
public class LivePricesTest
{
	private static final Gson GSON = new Gson();
	private static final int[] WANTED = {4151, 11802, 12954};   // whip, AGS, dragon defender (untraded: no entry)

	private static final String LATEST = "{\"data\":{"
		+ "\"2\":{\"high\":180,\"highTime\":1,\"low\":175,\"lowTime\":1},"
		+ "\"4151\":{\"high\":1500000,\"highTime\":1734600000,\"low\":1490000,\"lowTime\":1734600010},"
		+ "\"11802\":{\"high\":null,\"highTime\":null,\"low\":9000000,\"lowTime\":1734600020},"
		+ "\"99999\":{\"high\":5,\"low\":4}}}";
	private static final String DAY = "{\"data\":{"
		+ "\"4151\":{\"avgHighPrice\":1510000,\"highPriceVolume\":900,\"avgLowPrice\":1480000,\"lowPriceVolume\":1100},"
		+ "\"11802\":{\"avgHighPrice\":null,\"highPriceVolume\":0,\"avgLowPrice\":9100000,\"lowPriceVolume\":7}},"
		+ "\"timestamp\":1734595200}";

	@Test
	public void keepsOnlyWantedIdsAndSkipsNulls() throws IOException
	{
		int[][] latest = LivePrices.parseLatest(new StringReader(LATEST), WANTED, GSON);
		assertEquals(1_500_000, latest[0][0]);
		assertEquals(1_490_000, latest[1][0]);
		assertEquals(0, latest[0][1]);          // high is null: unknown
		assertEquals(9_000_000, latest[1][1]);
		assertEquals(0, latest[0][2]);          // not in the feed
		int[][] day = LivePrices.parseDay(new StringReader(DAY), WANTED, GSON);
		assertEquals(2000, day[0][0]);
		assertEquals(7, day[0][1]);
	}

	@Test
	public void livePricesLayOverRuneLitesAndMarkSlowSales() throws IOException
	{
		Prices live = LivePrices.combine(WANTED, LivePrices.parseLatest(new StringReader(LATEST), WANTED, GSON),
			LivePrices.parseDay(new StringReader(DAY), WANTED, GSON));
		Prices base = Prices.of(WANTED, new int[]{1_495_000, 9_050_000, 0}, new int[]{1_495_000, 9_050_000, 0});
		Prices p = base.withLive(live);
		assertEquals("buy at the instant-buy price", 1_500_000, p.buy(4151));
		assertEquals("sell at the instant-sell price", 1_490_000, p.sell(4151));
		assertEquals("no live high: keep RuneLite's", 9_050_000, p.buy(11802));
		assertEquals(9_000_000, p.sell(11802));
		assertEquals(2000, p.volume(4151));
		assertEquals(7, p.volume(11802));
		assertEquals(-1, p.volume(12954));     // the feed has nothing for it
		assertEquals(-1, base.volume(4151));   // RuneLite's prices carry no volume
		assertSame(base, base.withLive(null));
	}
}
