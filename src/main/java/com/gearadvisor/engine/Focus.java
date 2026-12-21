package com.gearadvisor.engine;

/**
 * What the Upgrades tab looks at. Combat: every style or one (melee, ranged, magic), against bosses, other monsters or
 * both, of one type (demons, dragons, undead, kalphites) or any, on a slayer task or not, or one monster you searched
 * for. Skilling: every skill or one, and within a skill its general gear or one
 * activity's ({@link Activity}). Filters left open let the ranking decide.
 */
public final class Focus
{
	public enum View
	{
		OVERALL("All styles"), MELEE("Melee"), RANGED("Ranged"), MAGIC("Magic"), SKILLING("Skilling");

		public final String label;

		View(String label)
		{
			this.label = label;
		}

		@Override
		public String toString()
		{
			return label;
		}

		public boolean combat()
		{
			return this != SKILLING;
		}

		/** One combat style, not all of them. */
		public boolean style()
		{
			return this == MELEE || this == RANGED || this == MAGIC;
		}
	}

	public enum Target
	{
		ANY("Bosses and monsters"), BOSSES("Bosses"), OTHERS("Monsters");

		public final String label;

		Target(String label)
		{
			this.label = label;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	/** What one combat style fights with: melee by attack type, ranged by weapon, magic by spellbook or staff. */
	public enum Weapon
	{
		ANY("Any style", null), STAB("Stab", View.MELEE), SLASH("Slash", View.MELEE), CRUSH("Crush", View.MELEE),
		BOWS("Standard (bows)", View.RANGED), CROSSBOWS("Heavy (crossbows)", View.RANGED),
		THROWN("Light (thrown)", View.RANGED), CHINS("Chinchompas", View.RANGED),
		POWERED("Powered staves", View.MAGIC), STANDARD("Standard spells", View.MAGIC),
		ANCIENT("Ancient Magicks", View.MAGIC), ARCEUUS("Arceuus spells", View.MAGIC);

		public final String label;
		public final View view;   // the style it narrows; null for ANY

		Weapon(String label, View view)
		{
			this.label = label;
			this.view = view;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	/** Monster types with gear made for them: {attribute, label}. */
	public static final String[][] TYPES = {{"demon", "Demons"}, {"dragon", "Dragons"}, {"undead", "Undead"},
		{"kalphite", "Kalphites"}};

	public static final Focus OVERALL = new Focus(View.OVERALL, Target.ANY, null, null, null);

	public final View view;
	public final Target target;     // combat only
	public final String monster;    // combat only: one monster by name; null = the target's set
	public final String skill;      // skilling only; null = every skill
	public final String activity;   // skilling with a skill only; null = General
	public final String type;       // combat only: a TYPES attribute; null = any
	public final boolean task;      // combat only: on a slayer task
	public final Weapon weapon;     // one style only, and one of that style's; ANY otherwise

	public Focus(View view, Target target, String monster, String skill, String activity)
	{
		this(view, target, monster, null, false, skill, activity);
	}

	public Focus(View view, Target target, String monster, String type, boolean task, String skill, String activity)
	{
		this(view, target, monster, type, task, Weapon.ANY, skill, activity);
	}

	public Focus(View view, Target target, String monster, String type, boolean task, Weapon weapon, String skill,
		String activity)
	{
		this.view = view == null ? View.OVERALL : view;
		boolean combat = this.view.combat();
		this.target = combat && target != null ? target : Target.ANY;
		this.monster = combat ? blank(monster) : null;
		this.skill = combat ? null : blank(skill);
		this.activity = this.skill == null ? null : blank(activity);
		String t = combat ? blank(type) : null;
		boolean known = false;
		for (String[] k : TYPES)
		{
			known |= k[0].equals(t);
		}
		this.type = known ? t : null;
		this.task = combat && task;
		this.weapon = weapon != null && weapon.view != null && weapon.view == this.view ? weapon : Weapon.ANY;
	}

	/** The same focus on another style (or All). */
	public Focus withView(View v)
	{
		return new Focus(v, target, monster, type, task, weapon, null, null);
	}

	/** The label of a TYPES attribute, or null. */
	public static String typeLabel(String attribute)
	{
		for (String[] k : TYPES)
		{
			if (k[0].equals(attribute))
			{
				return k[1];
			}
		}
		return null;
	}

	private static String blank(String s)
	{
		return s == null || s.trim().isEmpty() ? null : s.trim();
	}

	/** Reads the names the plugin stores; anything unknown falls back to All styles / Bosses and monsters. */
	public static Focus parse(String view, String target, String monster, String skill, String activity)
	{
		return parse(view, target, monster, null, false, skill, activity);
	}

	public static Focus parse(String view, String target, String monster, String type, boolean task, String skill,
		String activity)
	{
		return parse(view, target, monster, type, task, null, skill, activity);
	}

	public static Focus parse(String view, String target, String monster, String type, boolean task, String weapon,
		String skill, String activity)
	{
		return new Focus(lookup(View.class, view), lookup(Target.class, target), monster, type, task,
			lookup(Weapon.class, weapon), skill, activity);
	}

	private static <E extends Enum<E>> E lookup(Class<E> type, String name)
	{
		for (E e : type.getEnumConstants())
		{
			if (e.name().equals(name))
			{
				return e;
			}
		}
		return null;
	}

	@Override
	public String toString()
	{
		return view + (target != Target.ANY ? " · " + target : "") + (monster != null ? " · " + monster : "")
			+ (type != null ? " · " + typeLabel(type) : "") + (task ? " · on task" : "")
			+ (weapon != Weapon.ANY ? " · " + weapon : "")
			+ (skill != null ? " · " + skill : "") + (activity != null ? " · " + activity : "");
	}
}
