package com.gearadvisor.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A skill's activities: the part of its gear that matters there. General is every tool and outfit the skill has;
 * an activity keeps only its tools (by track name: Pickaxe, Axe, Felling axe, Harpoon) and, when it counts there, the
 * skill's XP outfit. Barbarian fishing, for one, uses no tool you upgrade, so it shows the outfit alone.
 */
public final class Activity
{
	public static final String GENERAL = "General";

	public final String skill, name;
	private final Set<String> tools;
	private final boolean outfit;

	private Activity(String skill, String name, boolean outfit, String... tools)
	{
		this.skill = skill;
		this.name = name;
		this.outfit = outfit;
		this.tools = new LinkedHashSet<>(Arrays.asList(tools));
	}

	private static final List<Activity> ALL = Collections.unmodifiableList(Arrays.asList(
		new Activity("Mining", "Motherlode Mine", true, "Pickaxe"),
		new Activity("Mining", "Shooting stars", true, "Pickaxe"),
		new Activity("Woodcutting", "Logs for profit (axe)", true, "Axe"),
		new Activity("Woodcutting", "XP (felling axe)", true, "Felling axe"),
		new Activity("Fishing", "Tempoross", true, "Harpoon"),
		new Activity("Fishing", "Harpoon fishing", true, "Harpoon"),
		new Activity("Fishing", "Barbarian fishing", true),
		new Activity("Fishing", "Aerial fishing", true),
		new Activity("Firemaking", "Wintertodt", true),
		new Activity("Farming", "Tithe Farm", true),
		new Activity("Construction", "Mahogany Homes", true)));

	/** The skills with gear to progress, in the order the filter lists them. */
	public static final List<String> SKILLS = Collections.unmodifiableList(Arrays.asList(
		"Mining", "Woodcutting", "Fishing", "Firemaking", "Farming", "Construction"));

	/** General first, then the skill's activities. */
	public static List<String> of(String skill)
	{
		List<String> out = new ArrayList<>();
		out.add(GENERAL);
		for (Activity a : ALL)
		{
			if (a.skill.equals(skill))
			{
				out.add(a.name);
			}
		}
		return out;
	}

	/** The activity by skill and name; null for General or a name it doesn't know. */
	public static Activity find(String skill, String name)
	{
		for (Activity a : ALL)
		{
			if (a.skill.equals(skill) && a.name.equals(name))
			{
				return a;
			}
		}
		return null;
	}

	/** Whether a track of this skill ("Pickaxe", "Outfit · Head") matters for the activity. */
	public boolean uses(String track)
	{
		return track.startsWith("Outfit") ? outfit : tools.contains(track);
	}
}
