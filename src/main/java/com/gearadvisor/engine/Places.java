package com.gearadvisor.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What players call a fight, not what the Wiki names its monster: places, raids and their short names ("colosseum",
 * "inferno", "fight caves", "cox", "tob", "toa", "gwd", "dt2", "cg", "kq") → the bosses there. The monster search
 * offers these too.
 */
public final class Places
{
	/** Name → its bosses; an "@Encounter" entry stands for the monsters the dataset marks as part of it. */
	private static final Map<String, List<String>> NAMES = new LinkedHashMap<>();

	private static void put(String names, String... monsters)
	{
		for (String n : names.split("\\|"))
		{
			NAMES.computeIfAbsent(n, k -> new ArrayList<>()).addAll(List.of(monsters));
		}
	}

	static
	{
		put("fortis colosseum|colosseum|sol", "Sol Heredit", "@Fortis Colosseum");
		put("the inferno|inferno|zuk", "TzKal-Zuk", "@The Inferno");
		put("tzhaar fight cave|fight caves|fight cave|jad", "TzTok-Jad", "@TzHaar Fight Cave");
		put("chambers of xeric|cox|raids 1|olm", "Great Olm", "Tekton", "Vasa Nistirio", "Vespula", "Muttadile",
			"Vanguard", "Ice demon", "@Chambers of Xeric");
		put("theatre of blood|tob|raids 2", "The Maiden of Sugadinti", "Pestilent Bloat", "Nylocas Vasilias",
			"Sotetseg", "Xarpus", "Verzik Vitur", "@Theatre of Blood");
		put("tombs of amascut|toa|raids 3|wardens", "Akkha", "Ba-Ba", "Kephri", "Zebak", "Tumeken's Warden",
			"Elidinis' Warden", "@Tombs of Amascut");
		put("god wars dungeon|gwd", "General Graardor", "Commander Zilyana", "K'ril Tsutsaroth", "Kree'arra", "Nex");
		put("bandos", "General Graardor");
		put("saradomin|sara", "Commander Zilyana");
		put("zamorak|zammy", "K'ril Tsutsaroth");
		put("armadyl|arma", "Kree'arra");
		put("zaros", "Nex");
		put("dagannoth kings|dks", "Dagannoth Rex", "Dagannoth Prime", "Dagannoth Supreme");
		put("barrows", "Ahrim the Blighted", "Dharok the Wretched", "Guthan the Infested", "Karil the Tainted",
			"Torag the Corrupted", "Verac the Defiled");
		put("desert treasure ii|dt2", "Vardorvis", "Duke Sucellus", "The Leviathan", "The Whisperer");
		put("grotesque guardians|ggs", "Dusk", "Dawn");
		put("the gauntlet|gauntlet", "Crystalline Hunllef", "@The Gauntlet");
		put("corrupted gauntlet|cg", "Corrupted Hunllef", "@Corrupted Gauntlet");
		put("royal titans|titans", "Branda the Fire Queen", "Eldric the Ice King");
		put("moons of peril|perilous moons|moons", "Blood Moon", "Blue Moon", "Eclipse Moon");
		put("wilderness bosses|wildy", "Callisto", "Artio", "Vet'ion", "Calvar'ion", "Venenatis", "Spindel",
			"Chaos Elemental", "Chaos Fanatic", "Crazy archaeologist", "Scorpia", "King Black Dragon");
		put("kq", "Kalphite Queen");
		put("kbd", "King Black Dragon");
		put("corp", "Corporeal Beast");
		put("hydra", "Alchemical Hydra");
		put("thermy", "Thermonuclear smoke devil");
		put("muspah", "Phantom Muspah");
		put("mole", "Giant Mole");
		put("huey", "The Hueycoatl");
		put("nightmare", "The Nightmare", "Phosani's Nightmare");
	}

	private Places()
	{
	}

	/** The bosses whose place or short name starts with what was typed (two letters or more), in table order. */
	public static List<String> find(String typed)
	{
		return find(typed, java.util.Collections.emptyMap());
	}

	/**
	 * As {@link #find(String)}, with each encounter's own monsters (the dataset's parts: "Chambers of Xeric" →
	 * Skeletal Mystic, ...) after its bosses.
	 */
	public static List<String> find(String typed, Map<String, List<String>> parts)
	{
		String q = typed.trim().toLowerCase(Locale.ROOT);
		List<String> out = new ArrayList<>();
		if (q.length() < 2)
		{
			return out;
		}
		for (Map.Entry<String, List<String>> e : NAMES.entrySet())
		{
			String name = e.getKey();
			if (name.startsWith(q) || name.contains(" " + q))
			{
				for (String m : e.getValue())
				{
					for (String n : m.startsWith("@") ? parts.getOrDefault(m.substring(1), List.of()) : List.of(m))
					{
						if (!out.contains(n))
						{
							out.add(n);
						}
					}
				}
			}
		}
		return out;
	}
}
