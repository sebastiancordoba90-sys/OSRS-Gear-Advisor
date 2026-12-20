package com.gearadvisor.data;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * The equipment dataset the pipeline writes (data/dataset.json, bundled gzipped). Items sit in an array sorted by id and
 * are found by binary search: no boxed map, no per-lookup garbage. Reading streams the JSON, so there is no tree in memory.
 * The field names are the contract with pipeline/src/main/kotlin/gearadvisor/pipeline/Dataset.kt.
 */
public final class Dataset
{
	public static final int VERSION = 1;
	private static final String RESOURCE = "/com/gearadvisor/dataset.json.gz";

	private final int[] ids;
	private final GearItem[] items;
	private final String generated;

	private Dataset(GearItem[] items, String generated)
	{
		Arrays.sort(items, Comparator.comparingInt(i -> i.id));
		this.items = items;
		this.ids = new int[items.length];
		for (int i = 0; i < items.length; i++)
		{
			ids[i] = items[i].id;
		}
		this.generated = generated;
	}

	public GearItem get(int itemId)
	{
		int i = Arrays.binarySearch(ids, itemId);
		return i < 0 ? null : items[i];
	}

	public int size()
	{
		return items.length;
	}

	/** The date the pipeline read the Wiki. */
	public String generated()
	{
		return generated;
	}

	public static Dataset loadBundled() throws IOException
	{
		InputStream raw = Dataset.class.getResourceAsStream(RESOURCE);
		if (raw == null)
		{
			throw new IOException("Dataset missing from the plugin jar: " + RESOURCE);
		}
		try (InputStream in = new GZIPInputStream(raw, 1 << 15))
		{
			return read(in);
		}
	}

	public static Dataset read(InputStream in) throws IOException
	{
		JsonReader r = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8));
		List<GearItem> items = new ArrayList<>();
		String generated = "";
		int version = -1;
		r.beginObject();
		while (r.hasNext())
		{
			switch (r.nextName())
			{
				case "version":
					version = r.nextInt();
					break;
				case "generated":
					generated = r.nextString();
					break;
				case "items":
					r.beginArray();
					while (r.hasNext())
					{
						items.add(readItem(r));
					}
					r.endArray();
					break;
				default:
					r.skipValue();
			}
		}
		r.endObject();
		if (version != VERSION)
		{
			throw new IOException("Dataset version " + version + ", this plugin reads version " + VERSION);
		}
		return new Dataset(items.toArray(new GearItem[0]), generated);
	}

	private static GearItem readItem(JsonReader r) throws IOException
	{
		int id = -1, str = 0, rstr = 0, prayer = 0, speed = 0, range = 0, buyLimit = 0;
		String name = "", page = null, style = "";
		Slot slot = Slot.OTHER;
		short[] atk = new short[5], def = new short[5];
		float mdmg = 0;
		boolean tradeable = false, members = false;
		r.beginObject();
		while (r.hasNext())
		{
			switch (r.nextName())
			{
				case "id": id = r.nextInt(); break;
				case "name": name = r.nextString(); break;
				case "page": page = r.nextString(); break;
				case "slot": slot = Slot.fromWiki(r.nextString()); break;
				case "atk": readShorts(r, atk); break;
				case "def": readShorts(r, def); break;
				case "str": str = r.nextInt(); break;
				case "rstr": rstr = r.nextInt(); break;
				case "mdmg": mdmg = (float) r.nextDouble(); break;
				case "prayer": prayer = r.nextInt(); break;
				case "speed": speed = r.nextInt(); break;
				case "range": range = r.nextInt(); break;
				case "style": style = r.nextString().intern(); break;
				case "tradeable": tradeable = r.nextBoolean(); break;
				case "members": members = r.nextBoolean(); break;
				case "buyLimit": buyLimit = r.nextInt(); break;
				default: r.skipValue();
			}
		}
		r.endObject();
		return new GearItem(id, name, page, slot, atk, def, (short) str, (short) rstr, (short) prayer, mdmg,
			(byte) speed, (byte) range, style, tradeable, members, buyLimit);
	}

	private static void readShorts(JsonReader r, short[] into) throws IOException
	{
		r.beginArray();
		for (int i = 0; r.hasNext(); i++)
		{
			int v = r.peek() == JsonToken.NULL ? skipNull(r) : r.nextInt();
			if (i < into.length)
			{
				into[i] = (short) v;
			}
		}
		r.endArray();
	}

	private static int skipNull(JsonReader r) throws IOException
	{
		r.nextNull();
		return 0;
	}
}
