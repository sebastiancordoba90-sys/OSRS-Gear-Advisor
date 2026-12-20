package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;
import java.util.Objects;

/**
 * A job an item does: a role in a slot. Items that share a purpose compete with each other; items that don't never
 * do, so a dragon dagger (special) is never "beaten" by a whip, and a Proselyte hauberk (prayer) is not beaten by a
 * Bandos chestplate.
 */
public final class Purpose
{
	public enum Role
	{
		MELEE("Melee"), RANGED("Ranged"), MAGIC("Magic"), PRAYER("Prayer"), TANK("Tank"), SPECIAL("Special attack"),
		TOOL("Tool"), OUTFIT("Outfit");

		final String label;

		Role(String label)
		{
			this.label = label;
		}
	}

	public final Role role;
	/** Ladder slot: the dataset slot, with two-handed folded into "weapon". */
	public final String slot;
	/**
	 * Melee weapons: the attack style index (GearItem.STAB, SLASH or CRUSH), else -1. Melee weapons are split by attack
	 * style so a whip (slash) never covers a stab weapon.
	 */
	public final int attackStyle;
	/** Tools and outfits: the skill name. Special attacks: the combat style ("melee", "ranged", "magic"). */
	public final String detail;

	Purpose(Role role, String slot, int attackStyle, String detail)
	{
		this.role = role;
		this.slot = slot;
		this.attackStyle = attackStyle;
		this.detail = detail;
	}

	/** The dataset ladder for this purpose, or null. Tool ladders are found by page instead (several per skill). */
	public String ladderKey()
	{
		switch (role)
		{
			case MELEE:
				return "melee/" + slot;
			case RANGED:
				return "ranged/" + slot;
			case MAGIC:
				return "magic/" + slot;
			case SPECIAL:
				return detail + "/special";
			default:
				return null;
		}
	}

	/** "Melee (slash) · Weapon", "Prayer · Body", "Mining · Tool". */
	public String label()
	{
		String head;
		if (role == Role.TOOL || role == Role.OUTFIT)
		{
			head = detail;
		}
		else if (role == Role.MELEE && attackStyle >= 0)
		{
			head = "Melee (" + STYLE_NAMES[attackStyle] + ")";
		}
		else if (role == Role.SPECIAL)
		{
			head = Character.toUpperCase(detail.charAt(0)) + detail.substring(1) + " special";
		}
		else
		{
			head = role.label;
		}
		String tail = role == Role.TOOL ? "Tool" : role == Role.OUTFIT ? "Outfit"
			: role == Role.SPECIAL ? "Weapon" : Character.toUpperCase(slot.charAt(0)) + slot.substring(1);
		return head + " · " + tail;
	}

	static final String[] STYLE_NAMES = {"stab", "slash", "crush"};

	static String ladderSlot(GearItem item)
	{
		String s = item.slot.name();
		return s.equals("TWO_HANDED") ? "weapon" : s.toLowerCase();
	}

	@Override
	public boolean equals(Object o)
	{
		if (!(o instanceof Purpose))
		{
			return false;
		}
		Purpose p = (Purpose) o;
		return role == p.role && attackStyle == p.attackStyle && slot.equals(p.slot) && Objects.equals(detail, p.detail);
	}

	@Override
	public int hashCode()
	{
		return Objects.hash(role, slot, attackStyle, detail);
	}

	@Override
	public String toString()
	{
		return label();
	}
}
