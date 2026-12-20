package com.gearadvisor.engine;

/**
 * What the Upgrades tab looks at. Combat: every style or one (melee, ranged, magic), against bosses, other monsters or
 * both, or one monster you searched for. Skilling: every skill or one, and within a skill its general gear or one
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

	public static final Focus OVERALL = new Focus(View.OVERALL, Target.ANY, null, null, null);

	public final View view;
	public final Target target;     // combat only
	public final String monster;    // combat only: one monster by name; null = the target's set
	public final String skill;      // skilling only; null = every skill
	public final String activity;   // skilling with a skill only; null = General

	public Focus(View view, Target target, String monster, String skill, String activity)
	{
		this.view = view == null ? View.OVERALL : view;
		boolean combat = this.view.combat();
		this.target = combat && target != null ? target : Target.ANY;
		this.monster = combat ? blank(monster) : null;
		this.skill = combat ? null : blank(skill);
		this.activity = this.skill == null ? null : blank(activity);
	}

	private static String blank(String s)
	{
		return s == null || s.trim().isEmpty() ? null : s.trim();
	}

	/** Reads the names the plugin stores; anything unknown falls back to All styles / Bosses and monsters. */
	public static Focus parse(String view, String target, String monster, String skill, String activity)
	{
		return new Focus(lookup(View.class, view), lookup(Target.class, target), monster, skill, activity);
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
			+ (skill != null ? " · " + skill : "") + (activity != null ? " · " + activity : "");
	}
}
