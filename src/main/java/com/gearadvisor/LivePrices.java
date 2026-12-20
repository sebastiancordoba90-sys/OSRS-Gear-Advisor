package com.gearadvisor;

import com.gearadvisor.engine.Prices;
import com.google.gson.Gson;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.Reader;
import java.util.Arrays;
import java.util.function.Consumer;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * The optional live price mode: the OSRS Wiki real-time price API (prices.runescape.wiki), the same source the Market
 * Helper uses. Two requests, /latest (instant-buy high, instant-sell low) then /24h (volume), with RuneLite's injected
 * OkHttp client, asynchronously. The JSON is read as a stream and only the ids the dataset needs are kept, so the
 * ~4 MB responses never sit in memory whole. Nothing about the player is sent.
 */
final class LivePrices
{
	static final String LATEST = "https://prices.runescape.wiki/api/v1/osrs/latest";
	static final String DAY = "https://prices.runescape.wiki/api/v1/osrs/24h";
	/** The Wiki asks API users for a descriptive User-Agent; this one names the plugin and nothing else. */
	static final String USER_AGENT = "osrs-gear-advisor (RuneLite plugin; live GE prices)";

	private final OkHttpClient http;
	private final Gson gson;

	LivePrices(OkHttpClient http, Gson gson)
	{
		this.http = http;
		this.gson = gson;
	}

	/** Fetches both endpoints; calls done with the prices, or with null on any failure. Never blocks the caller. */
	void fetch(int[] wantedSorted, Consumer<Prices> done)
	{
		get(LATEST, latest ->
		{
			if (latest == null)
			{
				done.accept(null);
				return;
			}
			get(DAY, day -> done.accept(day == null ? null : combine(wantedSorted, latest, day)), wantedSorted);
		}, wantedSorted);
	}

	/** {buy (high), sell (low)} or {volume, unused} per wanted id; 0 where the feed has nothing. */
	private void get(String url, Consumer<int[][]> done, int[] wanted)
	{
		Request req = new Request.Builder().url(url).header("User-Agent", USER_AGENT).build();
		http.newCall(req).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				done.accept(null);
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				int[][] out = null;
				try (ResponseBody body = response.body())
				{
					if (response.isSuccessful() && body != null)
					{
						out = url.equals(LATEST) ? parseLatest(body.charStream(), wanted, gson)
							: parseDay(body.charStream(), wanted, gson);
					}
				}
				catch (IOException | RuntimeException e)
				{
					out = null;
				}
				done.accept(out);
			}
		});
	}

	static Prices combine(int[] wanted, int[][] latest, int[][] day)
	{
		int[] volume = day[0].clone();
		for (int i = 0; i < volume.length; i++)
		{
			if (latest[0][i] <= 0 && latest[1][i] <= 0)
			{
				volume[i] = -1;
			}
		}
		return Prices.of(wanted, latest[0], latest[1], volume);
	}

	/** /latest: {"data":{"4151":{"high":1500000,"highTime":..,"low":1490000,"lowTime":..},..}} → {high[], low[]}. */
	static int[][] parseLatest(Reader in, int[] wanted, Gson gson) throws IOException
	{
		int[] high = new int[wanted.length], low = new int[wanted.length];
		readData(in, gson, wanted, (i, field, value) ->
		{
			if (field.equals("high"))
			{
				high[i] = value;
			}
			else if (field.equals("low"))
			{
				low[i] = value;
			}
		});
		return new int[][]{high, low};
	}

	/** /24h: {"data":{"4151":{"avgHighPrice":..,"highPriceVolume":512,"avgLowPrice":..,"lowPriceVolume":640}}} → {volume[]}. */
	static int[][] parseDay(Reader in, int[] wanted, Gson gson) throws IOException
	{
		int[] volume = new int[wanted.length];
		readData(in, gson, wanted, (i, field, value) ->
		{
			if (field.equals("highPriceVolume") || field.equals("lowPriceVolume"))
			{
				volume[i] = (int) Math.min((long) volume[i] + value, Integer.MAX_VALUE);
			}
		});
		return new int[][]{volume};
	}

	private interface Field
	{
		void accept(int index, String field, int value);
	}

	/** Streams the "data" object; for each wanted id, every numeric field goes to f. Everything else is skipped. */
	private static void readData(Reader in, Gson gson, int[] wanted, Field f) throws IOException
	{
		try (JsonReader r = gson.newJsonReader(in))
		{
			r.beginObject();
			while (r.hasNext())
			{
				if (!r.nextName().equals("data"))
				{
					r.skipValue();
					continue;
				}
				r.beginObject();
				while (r.hasNext())
				{
					int i = idIndex(r.nextName(), wanted);
					if (i < 0 || r.peek() != JsonToken.BEGIN_OBJECT)
					{
						r.skipValue();
						continue;
					}
					r.beginObject();
					while (r.hasNext())
					{
						String field = r.nextName();
						if (r.peek() == JsonToken.NUMBER)
						{
							f.accept(i, field, (int) Math.max(0, Math.min(r.nextLong(), Integer.MAX_VALUE)));
						}
						else
						{
							r.skipValue();
						}
					}
					r.endObject();
				}
				r.endObject();
			}
			r.endObject();
		}
	}

	private static int idIndex(String key, int[] wanted)
	{
		try
		{
			return Arrays.binarySearch(wanted, Integer.parseInt(key));
		}
		catch (NumberFormatException e)
		{
			return -1;
		}
	}
}
