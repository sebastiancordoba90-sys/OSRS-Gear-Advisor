package com.gearadvisor;

import net.runelite.client.RuneLite;
import net.runelite.client.externalplugins.ExternalPluginManager;

/** Starts a RuneLite developer client with Gear Advisor built in (no Plugin Hub involved). */
public class GearAdvisorLauncher
{
	public static void main(String[] args) throws Exception
	{
		ExternalPluginManager.loadBuiltin(GearAdvisorPlugin.class);
		RuneLite.main(args);
	}
}
