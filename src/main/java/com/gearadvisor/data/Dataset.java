package com.gearadvisor.data;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The equipment dataset the pipeline writes (bundled as a resource). Items sit in an array sorted by id and are found by
 * binary search: no boxed map, no per-lookup garbage. Reading streams the JSON, so there is no tree in memory, and
 * repeated strings (monsters, shops, quests, tags) are shared. The field names are the contract with
 * pipeline/src/main/kotlin/gearadvisor/pipeline/Dataset.kt.
 */
public final class Dataset
{
	public static final int VERSION = 5;
	private static final String RESOURCE = "/com/gearadvisor/dataset.json";
	static final byte[] NO_BYTES = new byte[0];
	static final short[] NO_SHORTS = new short[0];
	static final int[] NO_INTS = new int[0];
	static final String[] NO_STRINGS = new String[0];
	static final Source[] NO_SOURCES = new Source[0];

	private final int[] ids;
	private final GearItem[] items;
	private final Map<String, Ladder> ladders;
	private final Map<String, Monster> monsters;
	private final List<Monster> reference;
	private final List<Monster> focused;
	private final String generated;

	private Dataset(GearItem[] items, Map<String, Ladder> ladders, List<Monster> monsters, String generated)
	{
		Arrays.sort(items, Comparator.comparingInt(i -> i.id));
		this.items = items;
		this.ids = new int[items.length];
		for (int i = 0; i < items.length; i++)
		{
			ids[i] = items[i].id;
		}
		this.ladders = Collections.unmodifiableMap(ladders);
		Map<String, Monster> byName = new HashMap<>();
		List<Monster> ref = new ArrayList<>(), foc = new ArrayList<>();
		for (Monster m : monsters)
		{
			byName.put(m.name, m);
			if (m.focus != 0)
			{
				foc.add(m);
			}
			if (m.reference)
			{
				ref.add(m);
			}
		}
		this.monsters = byName;
		this.reference = Collections.unmodifiableList(ref);
		this.focused = Collections.unmodifiableList(foc);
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

	/** The i-th item in id order, for indexes built over the whole dataset (0 ≤ i &lt; size()). */
	public GearItem at(int i)
	{
		return items[i];
	}

	/** The date the pipeline read the Wiki. */
	public String generated()
	{
		return generated;
	}

	public Ladder ladder(String key)
	{
		return ladders.get(key);
	}

	public Collection<Ladder> ladders()
	{
		return ladders.values();
	}

	/** A monster by Wiki page name (as drop sources name it), or null. */
	private Map<String, Map<Integer, Double>> specVotes = Collections.emptyMap();

	/**
	 * The special attack weapons the Wiki's tables bring for a style ("melee", "ranged", "magic"), most brought first:
	 * each table's special row votes, its top tier counting most.
	 */
	public List<Integer> popularSpecs(String style)
	{
		Map<Integer, Double> v = specVotes.getOrDefault(style, Collections.emptyMap());
		List<Integer> out = new ArrayList<>(v.keySet());
		out.sort((a, b) -> Double.compare(v.get(b), v.get(a)));
		return out;
	}

	public Monster monster(String name)
	{
		return monsters.get(name);
	}

	/**
	 * Every monster's name, bosses or the rest, sorted: what the panel's monster search offers. Monsters inside a raid
	 * or minigame ({@link Monster#part()}) are left out: they're found by their encounter.
	 */
	/** Monsters a slayer master assigns, by name. */
	public Set<String> taskNames()
	{
		Set<String> out = new HashSet<>();
		for (Monster m : monsters.values())
		{
			if (m.task)
			{
				out.add(m.name);
			}
		}
		return out;
	}

	public List<String> monsterNames(boolean bosses)
	{
		List<String> out = new ArrayList<>();
		for (Monster m : monsters.values())
		{
			if (m.boss() == bosses && m.part == null)
			{
				out.add(m.name);
			}
		}
		Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
		return out;
	}

	/** Encounter → the monsters fought inside it ("Chambers of Xeric" → Skeletal Mystic, ...), sorted by encounter. */
	public Map<String, List<String>> parts()
	{
		Map<String, List<String>> out = new java.util.TreeMap<>();
		for (Monster m : monsters.values())
		{
			if (m.part != null)
			{
				out.computeIfAbsent(m.part, k -> new ArrayList<>()).add(m.name);
			}
		}
		return out;
	}

	/** The general reference monsters combat upgrades are judged against. */
	public List<Monster> referenceMonsters()
	{
		return reference;
	}

	/** Every monster a content focus lists (General, Slayer, Bossing, Raids, Wilderness). */
	public List<Monster> focusMonsters()
	{
		return focused;
	}

	public static Dataset loadBundled() throws IOException
	{
		InputStream raw = Dataset.class.getResourceAsStream(RESOURCE);
		if (raw == null)
		{
			throw new IOException("Dataset missing from the plugin jar: " + RESOURCE);
		}
		try (InputStream in = new BufferedInputStream(raw, 1 << 15))
		{
			return read(in);
		}
	}

	public static Dataset read(InputStream in) throws IOException
	{
		return new Reader(new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8))).read();
	}

	/** One read. Holds the string pool so equal strings become one object. */
	private static final class Reader
	{
		private final JsonReader r;
		private final Map<String, String> pool = new HashMap<>();

		Reader(JsonReader r)
		{
			this.r = r;
		}

		private String str() throws IOException
		{
			String s = r.nextString();
			String shared = pool.putIfAbsent(s, s);
			return shared != null ? shared : s;
		}

		Dataset read() throws IOException
		{
			List<GearItem> items = new ArrayList<>();
			Map<String, Ladder> ladders = new LinkedHashMap<>();
			List<Monster> monsters = new ArrayList<>();
			Map<String, List<Rec>> recs = new HashMap<>();
			String generated = "";
			int version = -1;
			r.beginObject();
			while (r.hasNext())
			{
				switch (r.nextName())
				{
					case "version":
						version = r.nextInt();
						if (version != VERSION)
						{
							throw new IOException("Dataset version " + version + ", this plugin reads version " + VERSION);
						}
						break;
					case "generated":
						generated = r.nextString();
						break;
					case "items":
						r.beginArray();
						while (r.hasNext())
						{
							items.add(item());
						}
						r.endArray();
						break;
					case "monsters":
						r.beginArray();
						while (r.hasNext())
						{
							monsters.add(monster());
						}
						r.endArray();
						break;
					case "recs":
						r.beginArray();
						while (r.hasNext())
						{
							rec(recs);
						}
						r.endArray();
						break;
					case "ladders":
						r.beginArray();
						while (r.hasNext())
						{
							Ladder l = ladder();
							ladders.put(l.key, l);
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
				throw new IOException("Dataset has no version, this plugin reads version " + VERSION);
			}
			Map<String, Map<Integer, Double>> specs = new HashMap<>();
			for (Monster m : monsters)
			{
				List<Rec> l = recs.get(m.name);
				if (l != null)
				{
					m.recs = Collections.unmodifiableList(l);
					for (Rec rec : l)
					{
						m.halberd |= rec.style.equals("melee") && !m.hitBy(Monster.HIT_MELEE);
					}
					for (Rec rec : l)
					{   // each table's special row votes for its weapons, a top-tier pick counting most
						int[][] t = rec.special();
						for (int i = 0; i < t.length; i++)
						{
							for (int id : t[i])
							{
								specs.computeIfAbsent(rec.style, k -> new HashMap<>()).merge(id, 1.0 / (i + 1), Double::sum);
							}
						}
					}
				}
			}
			Dataset d = new Dataset(items.toArray(new GearItem[0]), ladders, monsters, generated);
			d.specVotes = specs;
			return d;
		}

		private GearItem item() throws IOException
		{
			GearItem.Builder b = new GearItem.Builder();
			r.beginObject();
			while (r.hasNext())
			{
				switch (r.nextName())
				{
					case "id": b.id = r.nextInt(); break;
					case "name": b.name = r.nextString(); break;
					case "page": b.page = str(); break;
					case "slot": b.slot = Slot.fromWiki(r.nextString()); break;
					case "atk": shorts(b.atk); break;
					case "def": shorts(b.def); break;
					case "str": b.str = r.nextInt(); break;
					case "rstr": b.rstr = r.nextInt(); break;
					case "mdmg": b.mdmg = (float) r.nextDouble(); break;
					case "prayer": b.prayer = r.nextInt(); break;
					case "speed": b.speed = r.nextInt(); break;
					case "range": b.range = r.nextInt(); break;
					case "style": b.style = str(); break;
					case "tradeable": b.tradeable = r.nextBoolean(); break;
					case "members": b.members = r.nextBoolean(); break;
					case "buyLimit": b.buyLimit = r.nextInt(); break;
					case "alch": b.alch = r.nextInt(); break;
					case "req":
						byte[][] req = skillLevels();
						b.reqSkills = req[0];
						b.reqLevels = req[1];
						break;
					case "quests": b.quests = strings(); break;
					case "tags": b.tags = strings(); break;
					case "src": b.sources = sources(); break;
					case "dis": b.dismantles = r.nextBoolean(); break;
					case "spe": b.specEnergy = r.nextInt(); break;
					case "spt": b.specText = str(); break;
					default: r.skipValue();
				}
			}
			r.endObject();
			return new GearItem(b);
		}

		private Source[] sources() throws IOException
		{
			List<Source> out = new ArrayList<>(4);
			r.beginArray();
			while (r.hasNext())
			{
				Source s = source();
				if (s != null)
				{
					out.add(s);
				}
			}
			r.endArray();
			return out.isEmpty() ? NO_SOURCES : out.toArray(new Source[0]);
		}

		/** One source, or null for a type this version doesn't know. */
		private Source source() throws IOException
		{
			Source.Type type = null;
			String from = null, currency = null;
			float chance = 0;
			int level = 0, price = 0;
			List<String> mats = new ArrayList<>(2);
			List<Short> qty = new ArrayList<>(2);
			List<Integer> ids = new ArrayList<>(2);
			byte[][] skills = {NO_BYTES, NO_BYTES};
			r.beginObject();
			while (r.hasNext())
			{
				switch (r.nextName())
				{
					case "t":
						String t = r.nextString();
						type = "drop".equals(t) ? Source.Type.DROP
							: "shop".equals(t) ? Source.Type.SHOP
							: "make".equals(t) ? Source.Type.MAKE : null;
						break;
					case "from": from = str(); break;
					case "p": chance = (float) r.nextDouble(); break;
					case "lvl": level = r.nextInt(); break;
					case "gp": price = r.nextInt(); break;
					case "cur": currency = str(); break;
					case "mats": materials(mats, qty, ids); break;
					case "skills": skills = skillLevels(); break;
					default: r.skipValue();
				}
			}
			r.endObject();
			if (type == null)
			{
				return null;
			}
			short[] q = qty.isEmpty() ? NO_SHORTS : new short[qty.size()];
			int[] mid = ids.isEmpty() ? NO_INTS : new int[ids.size()];
			for (int i = 0; i < q.length; i++)
			{
				q[i] = qty.get(i);
				mid[i] = ids.get(i);
			}
			return new Source(type, from, chance, (short) level, price, currency,
				mats.isEmpty() ? NO_STRINGS : mats.toArray(new String[0]), q, mid, skills[0], skills[1]);
		}

		private void materials(List<String> names, List<Short> quantities, List<Integer> ids) throws IOException
		{
			r.beginArray();
			while (r.hasNext())
			{
				String n = null;
				int q = 1, id = 0;
				r.beginObject();
				while (r.hasNext())
				{
					String k = r.nextName();
					if ("n".equals(k))
					{
						n = str();
					}
					else if ("q".equals(k))
					{
						q = r.nextInt();
					}
					else if ("id".equals(k))
					{
						id = r.nextInt();
					}
					else
					{
						r.skipValue();
					}
				}
				r.endObject();
				if (n != null)
				{
					names.add(n);
					quantities.add((short) Math.min(q, Short.MAX_VALUE));
					ids.add(id);
				}
			}
			r.endArray();
		}

		private Monster monster() throws IOException
		{
			String name = "";
			int cb = 0, hp = 0;
			short[] lvl = new short[2], def = new short[7];
			String[] attr = NO_STRINGS;
			boolean ref = false;
			int focus = 0, styles = 0;
			boolean boss = false, task = false;
			String weak = null, part = null;
			int weakPct = 0;
			r.beginObject();
			while (r.hasNext())
			{
				switch (r.nextName())
				{
					case "name": name = r.nextString(); break;
					case "cb": cb = r.nextInt(); break;
					case "hp": hp = r.nextInt(); break;
					case "lvl": shorts(lvl); break;
					case "def": shorts(def); break;
					case "attr": attr = strings(); break;
					case "ref": ref = r.nextBoolean(); break;
					case "focus": focus = bits(strings(), Monster.FOCUS_NAMES); break;
					case "styles": styles = bits(strings(), Monster.STYLE_NAMES); break;
					case "boss": boss = r.nextBoolean(); break;
					case "weak": weak = str(); break;
					case "weakPct": weakPct = r.nextInt(); break;
					case "part": part = str(); break;
					case "task": task = r.nextBoolean(); break;
					default: r.skipValue();
				}
			}
			r.endObject();
			Monster m = new Monster(name, cb, hp, lvl[0], lvl[1], def, attr, ref, focus, styles, boss);
			m.weak = weak;
			m.weakPct = weakPct;
			m.part = part;
			m.task = task;
			return m;
		}

		/** One recommended-equipment table, added to its monster's list. */
		private void rec(Map<String, List<Rec>> into) throws IOException
		{
			String monster = "", style = "", label = null;
			Map<Slot, int[][]> tiers = new EnumMap<>(Slot.class);
			int[][] special = new int[0][];
			r.beginObject();
			while (r.hasNext())
			{
				switch (r.nextName())
				{
					case "m": monster = str(); break;
					case "s": style = str(); break;
					case "l": label = str(); break;
					case "t":
						r.beginObject();
						while (r.hasNext())
						{
							String key = r.nextName();
							Slot slot = Slot.fromWiki(key);
							List<int[]> cells = new ArrayList<>();
							r.beginArray();
							while (r.hasNext())
							{
								List<Integer> ids = new ArrayList<>();
								r.beginArray();
								while (r.hasNext())
								{
									ids.add(r.nextInt());
								}
								r.endArray();
								int[] cell = new int[ids.size()];
								for (int i = 0; i < cell.length; i++)
								{
									cell[i] = ids.get(i);
								}
								cells.add(cell);
							}
							r.endArray();
							if ("special".equals(key))
							{
								special = cells.toArray(new int[0][]);
							}
							else if (slot != Slot.OTHER)
							{
								tiers.put(slot, cells.toArray(new int[0][]));
							}
						}
						r.endObject();
						break;
					default: r.skipValue();
				}
			}
			r.endObject();
			into.computeIfAbsent(monster, k -> new ArrayList<>()).add(new Rec(style, label, tiers, special));
		}

		/** Names to bits by their place in a list; unknown names are ignored (a newer dataset may add some). */
		private static int bits(String[] names, String[] known)
		{
			int out = 0;
			for (String n : names)
			{
				for (int i = 0; i < known.length; i++)
				{
					if (known[i].equals(n))
					{
						out |= 1 << i;
					}
				}
			}
			return out;
		}

		private Ladder ladder() throws IOException
		{
			String key = "";
			String[] pages = NO_STRINGS;
			byte[] tiers = NO_BYTES;
			r.beginObject();
			while (r.hasNext())
			{
				switch (r.nextName())
				{
					case "key": key = r.nextString(); break;
					case "pages": pages = strings(); break;
					case "tier": tiers = tiers(); break;
					default: r.skipValue();
				}
			}
			r.endObject();
			if (tiers.length != pages.length)
			{
				tiers = new byte[pages.length];
				Arrays.fill(tiers, (byte) -1);
			}
			return new Ladder(key, pages, tiers);
		}

		private byte[] tiers() throws IOException
		{
			List<String> names = Arrays.asList(Ladder.TIERS);
			byte[] out = new byte[16];
			int n = 0;
			r.beginArray();
			while (r.hasNext())
			{
				byte t;
				if (r.peek() == JsonToken.NULL)
				{
					r.nextNull();
					t = -1;
				}
				else
				{
					t = (byte) names.indexOf(r.nextString());
				}
				if (n == out.length)
				{
					out = Arrays.copyOf(out, n * 2);
				}
				out[n++] = t;
			}
			r.endArray();
			return Arrays.copyOf(out, n);
		}

		/** Reads {"Attack":70,...} into {skill indexes, levels}; skills this version doesn't know are skipped. */
		private byte[][] skillLevels() throws IOException
		{
			byte[] s = new byte[Skills.NAMES.length];
			byte[] l = new byte[Skills.NAMES.length];
			int n = 0;
			r.beginObject();
			while (r.hasNext())
			{
				int idx = Skills.index(r.nextName());
				int level = r.nextInt();
				if (idx >= 0 && n < s.length)
				{
					s[n] = (byte) idx;
					l[n++] = (byte) Math.min(level, 127);
				}
			}
			r.endObject();
			return n == 0 ? new byte[][]{NO_BYTES, NO_BYTES} : new byte[][]{Arrays.copyOf(s, n), Arrays.copyOf(l, n)};
		}

		private String[] strings() throws IOException
		{
			List<String> out = new ArrayList<>();
			r.beginArray();
			while (r.hasNext())
			{
				out.add(str());
			}
			r.endArray();
			return out.isEmpty() ? NO_STRINGS : out.toArray(new String[0]);
		}

		private void shorts(short[] into) throws IOException
		{
			r.beginArray();
			for (int i = 0; r.hasNext(); i++)
			{
				int v;
				if (r.peek() == JsonToken.NULL)
				{
					r.nextNull();
					v = 0;
				}
				else
				{
					v = r.nextInt();
				}
				if (i < into.length)
				{
					into[i] = (short) v;
				}
			}
			r.endArray();
		}
	}
}
