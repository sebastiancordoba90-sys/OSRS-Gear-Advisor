package com.gearadvisor;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Units;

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

	@ConfigSection(name = "Upgrades", description = "How upgrades are filtered", position = 10)
	String UPGRADES = "upgrades";

	@ConfigItem(
		keyName = "budget",
		name = "Budget (main)",
		description = "Only list upgrades whose cost, less what selling the gear they replace brings in, fits this many"
			+ " coins. 0 = no limit. The panel also marks what your cash and sales can't cover yet.",
		position = 11,
		section = UPGRADES
	)
	@Units(" gp")
	default int budget()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "maxHours",
		name = "Time limit (ironman)",
		description = "Only list upgrades expected to take at most this many hours. 0 = no limit.",
		position = 12,
		section = UPGRADES
	)
	default int maxHours()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "keep",
		name = "Items to keep",
		description = "Never suggest getting rid of these (comma separated). The Keep button in the panel adds to it.",
		position = 13,
		section = UPGRADES
	)
	default String keep()
	{
		return "";
	}

	@ConfigSection(name = "Bank", description = "What the bank shows while it's open", position = 20)
	String BANK = "bank";

	@ConfigItem(
		keyName = "bankSell",
		name = "Frame gear you could sell",
		description = "A red frame around gear in your bank that better gear you own already outdoes (the Sell tab's"
			+ " list). \"Find in bank\" in the panel works either way.",
		position = 21,
		section = BANK
	)
	default boolean bankSell()
	{
		return false;
	}

	@ConfigSection(name = "Prices", description = "Where prices come from", position = 30)
	String PRICES = "prices";

	@ConfigItem(
		keyName = "precisePrices",
		name = "Live buy/sell prices",
		description = "Off: RuneLite's own Wiki price (one average per item, no extra requests). On: the Wiki's live"
			+ " instant-buy and instant-sell prices and daily volume, fetched from prices.runescape.wiki at most every"
			+ " 5 minutes while the panel is open.",
		warning = "This makes the plugin contact prices.runescape.wiki, a third-party site that RuneLite does not run."
			+ " The request carries no account or character details, but the site sees your IP address. Turn it on?",
		position = 31,
		section = PRICES
	)
	default boolean precisePrices()
	{
		return false;
	}

	// The Upgrades tab's filters, set from the panel (not shown in the settings).

	@ConfigItem(keyName = "focusView", name = "", description = "", hidden = true)
	default String focusView()
	{
		return "OVERALL";
	}

	@ConfigItem(keyName = "focusTarget", name = "", description = "", hidden = true)
	default String focusTarget()
	{
		return "ANY";
	}

	@ConfigItem(keyName = "focusMonster", name = "", description = "", hidden = true)
	default String focusMonster()
	{
		return "";
	}

	@ConfigItem(keyName = "focusSkill", name = "", description = "", hidden = true)
	default String focusSkill()
	{
		return "";
	}

	@ConfigItem(keyName = "focusActivity", name = "", description = "", hidden = true)
	default String focusActivity()
	{
		return "";
	}

	@ConfigItem(keyName = "focusType", name = "", description = "", hidden = true)
	default String focusType()
	{
		return "";
	}

	@ConfigItem(keyName = "focusTask", name = "", description = "", hidden = true)
	default boolean focusTask()
	{
		return false;
	}

	@ConfigItem(keyName = "focusWeapon", name = "", description = "", hidden = true)
	default String focusWeapon()
	{
		return "";
	}
}
