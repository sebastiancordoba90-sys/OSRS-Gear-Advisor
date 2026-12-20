package com.gearadvisor.engine;

/**
 * What you're looking at in the Upgrades tab: everything (Overall), one combat style, or skilling, with filters that
 * depend on it: a weapon type and a target for a combat style (melee: stab, slash or crush; ranged: bows, crossbows or
 * thrown; magic: spells or powered staves; target: any monster, bosses, or everything else), a skill for skilling.
 * Filters left on "Any" let the ranking decide.
 */
public final class Focus
{
	public enum View
	{
		OVERALL("Overall"), MELEE("Melee"), RANGED("Ranged"), MAGIC("Magic"), SKILLING("Skilling");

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
			return this == MELEE || this == RANGED || this == MAGIC;
		}
	}

	public enum Target
	{
		ANY("Any monster"), BOSSES("Bosses"), OTHERS("Non-boss");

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

	public enum Weapon
	{
		ANY("Any weapon", null), STAB("Stab", View.MELEE), SLASH("Slash", View.MELEE), CRUSH("Crush", View.MELEE),
		BOWS("Bows", View.RANGED), CROSSBOWS("Crossbows", View.RANGED), THROWN("Thrown", View.RANGED),
		SPELLS("Spells", View.MAGIC), POWERED("Powered staves", View.MAGIC);

		public final String label;
		public final View view;   // the combat style it narrows; null for ANY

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

	public static final Focus OVERALL = new Focus(View.OVERALL, Target.ANY, Weapon.ANY, null);

	public final View view;
	public final Target target;   // combat views only
	public final Weapon weapon;   // combat views only, and only one that narrows this view's style
	public final String skill;    // skilling only; null = every skill

	public Focus(View view, Target target, Weapon weapon, String skill)
	{
		this.view = view == null ? View.OVERALL : view;
		boolean combat = this.view.combat();
		this.target = combat && target != null ? target : Target.ANY;
		this.weapon = combat && weapon != null && weapon.view == this.view ? weapon : Weapon.ANY;
		this.skill = this.view == View.SKILLING && skill != null && !skill.isEmpty() ? skill : null;
	}

	/** Reads the names the plugin stores; anything unknown falls back to Overall / Any. */
	public static Focus parse(String view, String target, String weapon, String skill)
	{
		return new Focus(lookup(View.class, view), lookup(Target.class, target), lookup(Weapon.class, weapon), skill);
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

	/** Whether this focus narrows the given combat style (its target and weapon apply to it). */
	boolean narrows(Dps.Style s)
	{
		return view.name().equals(s.name());
	}

	@Override
	public String toString()
	{
		return view + (target != Target.ANY ? " · " + target : "") + (weapon != Weapon.ANY ? " · " + weapon : "")
			+ (skill != null ? " · " + skill : "");
	}
}
