package com.gearadvisor;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(GearAdvisorConfig.GROUP)
public interface GearAdvisorConfig extends Config
{
	String GROUP = "gearadvisor";

	enum AccountMode
	{
		AUTO("Detect"), MAIN("Main"), IRONMAN("Ironman"), HARDCORE("Hardcore ironman"), ULTIMATE("Ultimate ironman"),
		GROUP("Group ironman"), HARDCORE_GROUP("Hardcore group ironman"), UNRANKED_GROUP("Unranked group ironman");

		private final String label;

		AccountMode(String label)
		{
			this.label = label;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	@ConfigItem(
		keyName = "accountMode",
		name = "Account mode",
		description = "Detect reads your account type from the game. Choose one to plan as another mode, e.g. as an"
			+ " ironman on a main.",
		position = 1
	)
	default AccountMode accountMode()
	{
		return AccountMode.AUTO;
	}
}
