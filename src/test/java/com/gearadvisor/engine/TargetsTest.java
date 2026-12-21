package com.gearadvisor.engine;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Monster;
import com.gearadvisor.data.Rec;
import com.gearadvisor.data.Skills;
import com.gearadvisor.data.Slot;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * What the advice must get right about a fight: ornamented copies, ammo that fits, hybrid armour, gear for a type of
 * monster, spellbooks, the Wiki's bosses and its recommended gear per monster.
 */
public class TargetsTest
{
	private static Dataset ds;
	private static Engine engine;

	@BeforeClass
	public static void load() throws IOException
	{
		ds = Dataset.loadBundled();
		engine = new Engine(ds);
	}

	@Test
	public void ornamentedCopiesAreNeverSuggested()
	{
		for (String n : new String[]{"Dragon scimitar (or)", "Trident of the Seas (o)", "Trident of the Seas (full) (o)"})
		{
			assertTrue(n, engine.cosmetic(byName(n)));
		}
		for (int i = 0; i < ds.size(); i++)
		{   // the copy named like the plain ward but on the (or) page
			GearItem g = ds.at(i);
			if (g.page().equals("Malediction ward (or)"))
			{
				assertTrue(g + " on " + g.page(), engine.cosmetic(g));
			}
		}
		assertFalse(engine.cosmetic(item("Dragon scimitar")));
		assertFalse(engine.cosmetic(item("Malediction ward")));
		Analysis a = analyse(focus(Focus.View.OVERALL, null), "Rune scimitar", "Mystic fire staff");
		for (List<Analysis.Track> tracks : a.tracks.values())
		{
			for (Analysis.Track t : tracks)
			{
				for (Upgrade u : t.rungs)
				{
					assertFalse("suggested " + u.target, engine.cosmetic(u.target));
				}
			}
		}
	}

	@Test
	public void arrowsAndBoltsAreDifferentAmmoAndBoltsMustFitTheCrossbow()
	{
		assertEquals("arrow", Engine.ammoClass(item("Rune arrow")));
		assertEquals("bolt", Engine.ammoClass(item("Runite bolts")));
		Analysis a = analyse(focus(Focus.View.OVERALL, null), "Magic shortbow", "Rune arrow", "Rune crossbow",
			"Runite bolts");
		assertTrue("arrows aren't outdone by bolts: " + a.redundant,
			a.redundant.stream().noneMatch(s -> s.item.name.equals("Rune arrow")));
		GearItem sunlight = item("Hunters' sunlight crossbow");
		assertTrue(Dps.firesAmmo(sunlight, item("Sunlight antler bolts")));
		assertFalse(Dps.firesAmmo(sunlight, item("Amethyst broad bolts")));
	}

	@Test
	public void hybridArmourCountsForEveryStyleItHelps()
	{
		for (String n : new String[]{"Avernic treads (max)", "Barrows gloves"})
		{
			List<Purpose.Role> roles = new ArrayList<>();
			Roles.of(item(n)).forEach(p -> roles.add(p.role));
			assertTrue(n + " " + roles, roles.containsAll(Arrays.asList(Purpose.Role.MELEE, Purpose.Role.RANGED,
				Purpose.Role.MAGIC)));
		}
		Analysis a = analyse(focus(Focus.View.OVERALL, null), "Avernic treads (max)", "Barrows gloves", "Abyssal whip",
			"Magic shortbow", "Rune arrow", "Mystic fire staff");
		for (List<Analysis.Track> tracks : a.tracks.values())
		{
			for (Analysis.Track t : tracks)
			{
				for (Upgrade u : t.rungs)
				{
					assertFalse(t.group + ": " + u.target, u.target.name.equals("Climbing boots")
						|| u.target.name.startsWith("Shayzien gloves"));
				}
			}
		}
	}

	@Test
	public void gearForATypeOfMonsterCountsAgainstIt()
	{
		Combat c = combat();
		Monster ankou = ds.monster("Ankou"), demon = ds.monster("Greater demon");
		assertTrue(ankou.is("undead"));
		double plain = Dps.vs(Dps.Style.MELEE, set("Abyssal whip", "Amulet of fury"), c, ankou).dps;
		double salve = Dps.vs(Dps.Style.MELEE, set("Abyssal whip", "Salve amulet(ei)"), c, ankou).dps;
		assertTrue("salve vs undead: " + salve + " > " + plain, salve > plain);
		assertArrayEquals("arclight vs a demon", new double[]{1.7, 1.7},
			Dps.bonus(Dps.Style.MELEE, new Dps.Totals(set("Arclight"), Dps.Style.MELEE), c, demon), 1e-9);
		assertArrayEquals("nothing for the whip", new double[]{1, 1},
			Dps.bonus(Dps.Style.MELEE, new Dps.Totals(set("Abyssal whip"), Dps.Style.MELEE), c, demon), 1e-9);
		// a dragonfire shield stands in for an anti-dragon shield; nothing else does
		Analysis a = analyse(focus(Focus.View.OVERALL, null), "Anti-dragon shield", "Dragon defender", "Abyssal whip");
		assertTrue(a.redundant.stream().noneMatch(s -> s.item.name.equals("Anti-dragon shield")));
	}

	@Test
	public void spellbooksAndElementalWeakness()
	{
		Combat c = combat();
		Monster doom = ds.monster("Doom of Mokhaiotl");
		assertTrue(doom.is("demon"));
		double purging = Dps.vs(Dps.Style.MAGIC, set("Purging staff"), c, doom).dps;
		double trident = Dps.vs(Dps.Style.MAGIC, set("Trident of the Seas"), c, doom).dps;
		assertTrue("demonbane with the purging staff beats the trident: " + purging + " vs " + trident, purging > trident);
		c.weapon = Focus.Weapon.POWERED;
		assertEquals(0, Dps.vs(Dps.Style.MAGIC, set("Purging staff"), c, doom).dps, 0);
		c.weapon = Focus.Weapon.STANDARD;
		assertEquals(0, Dps.vs(Dps.Style.MAGIC, set("Trident of the Seas"), c, doom).dps, 0);
		c.weapon = Focus.Weapon.ANCIENT;
		assertTrue(Dps.vs(Dps.Style.MAGIC, set("Kodai wand"), c, doom).dps > 0);
		assertEquals("Staff of fire has no Ancient Magicks", 0,
			Dps.vs(Dps.Style.MAGIC, set("Staff of fire"), c, doom).dps, 0);
		c.weapon = Focus.Weapon.STAB;   // a melee filter leaves magic alone
		assertTrue(Dps.vs(Dps.Style.MAGIC, set("Staff of fire"), c, doom).dps > 0);
		Focus f = Focus.parse("MAGIC", "BOSSES", "Doom of Mokhaiotl", null, false, "ARCEUUS", null, null);
		assertEquals(Focus.Weapon.ARCEUUS, f.weapon);
		assertEquals("a weapon is one style's", Focus.Weapon.ANY,
			Focus.parse("MELEE", null, null, null, false, "ARCEUUS", null, null).weapon);
	}

	@Test
	public void theWikisBossesCanBeFound()
	{
		List<String> bosses = ds.monsterNames(true);
		for (String b : new String[]{"Vardorvis", "Maggot King", "Doom of Mokhaiotl"})
		{
			assertTrue(b, bosses.contains(b));
		}
		assertEquals("fire", ds.monster("Vardorvis").weakness());
		assertEquals(35, ds.monster("Vardorvis").weaknessPercent());
	}

	@Test
	public void aSearchedMonsterIsRankedByTheWikisRecommendedGear()
	{
		Monster doom = ds.monster("Doom of Mokhaiotl");
		assertFalse(doom.recs().isEmpty());
		Rec ranged = doom.recs().get(0);
		assertEquals("ranged", ranged.style);
		assertTrue(ranged.covers(Slot.WEAPON));
		for (Monster m : Arrays.asList(doom, ds.monster("Vardorvis")))
		{
			for (Rec r : m.recs())
			{
				for (Slot s : Slot.values())
				{
					for (int[] tier : r.tiers(s))
					{
						for (int id : tier)
						{
							GearItem g = ds.get(id);
							assertNotNull(m + " " + s + " " + id, g);
							assertFalse(m + " " + r + " names a worn copy: " + g,
								g.name.matches("(?i).*\\((damaged|broken|uncharged|inactive)\\).*"));
						}
					}
				}
			}
		}
		Analysis a = analyse(focus(Focus.View.OVERALL, "Doom of Mokhaiotl"), "Noxious halberd", "Armadyl crossbow",
			"Ruby bolts (e)", "Purging staff", "Oathplate legs");
		assertTrue("the Wiki fights Doom with ranged, not magic", a.tracks.get("Magic").isEmpty());
		assertFalse(a.tracks.get("Ranged").isEmpty());
		for (Analysis.Track t : a.tracks.get("Ranged"))
		{
			for (Upgrade u : t.rungs)
			{
				assertTrue(u.gainLabel, u.gainLabel.contains("vs Doom of Mokhaiotl"));
			}
		}
		assertTrue(a.wikiTables().contains("Ranged"));
		// the halberd is in the melee punish table's top tier: nothing to suggest there
		assertTrue(a.tracks.get("Melee").isEmpty());
	}

	@Test
	public void theSlotKeepsWhatYouWearWhenAnUpgradeAddsNoDps()
	{
		Analysis a = analyse(focus(Focus.View.OVERALL, "Maggot King"), "Oathplate legs", "Abyssal whip");
		Analysis.Setup melee = a.setups.get(0);
		assertTrue(melee.items.toString(), melee.items.stream().anyMatch(g -> g.name.equals("Oathplate legs")));
	}

	@Test
	public void aCrossbowIsOnlyOfferedBoltsItCanFire()
	{
		assertEquals("antler bolt", Engine.ammoClass(item("Moonlight antler bolts")));
		assertEquals("ascension bolt", Engine.ammoClass(item("Diamond ascension bolts")));
		for (String monster : new String[]{null, "Doom of Mokhaiotl"})
		{
			Analysis a = analyse(focus(Focus.View.RANGED, monster), "Hunters' sunlight crossbow",
				"Sunlight antler bolts");
			for (Analysis.Track t : a.tracks.get("Ranged"))
			{
				for (Upgrade u : t.rungs)
				{
					if (Loadouts.slotOf(u.target) == Slot.AMMO)
					{
						assertTrue(monster + ": " + u.target, u.target.name.contains("antler bolts"));
					}
				}
			}
			Progression p = a.progression("Ranged", Slot.AMMO);
			for (Progression.Step st : p.steps)
			{
				for (Progression.Node n : st.nodes)
				{
					assertTrue(monster + " tree: " + n, n.item.name.contains("antler bolts"));
				}
			}
		}
	}

	@Test
	public void anItemOnlyGotUnchargedIsStillSuggested()
	{
		GearItem eye = byName("Eye of Ayak (uncharged)");
		assertTrue(engine.obtainable(eye));
		assertFalse("its charged copy can't be bought or looted", engine.obtainable(item("Eye of Ayak")));
		assertFalse("a damaged copy with a working one to get", engine.obtainable(byName("Torva platelegs (damaged)")));
		Analysis a = analyse(focus(Focus.View.MAGIC, null), "Trident of the Swamp");
		Progression p = a.progression("Magic", Slot.WEAPON);
		assertTrue(p.toString(), p.steps.stream().anyMatch(st -> st.nodes.stream()
			.anyMatch(n -> n.item.page().equals("Eye of Ayak"))));
	}

	@Test
	public void aSlotsProgressionClimbsToTheBestInSlotAndMarksWhereYouAre()
	{
		Analysis a = analyse(focus(Focus.View.MELEE, null), "Abyssal whip", "Dragon defender", "Fire cape");
		Progression p = a.progression("Melee", Slot.WEAPON);
		assertTrue(p.toString(), p.here >= 0 && p.here < p.steps.size() - 1);
		assertTrue(p.steps.get(p.here).nodes.stream().anyMatch(n -> n.worn && n.item.name.equals("Abyssal whip")));
		double last = Double.NEGATIVE_INFINITY;
		for (Progression.Step st : p.steps)
		{
			double best = st.nodes.stream().filter(n -> !n.owned).mapToDouble(n -> n.gain).max().orElse(last);
			assertTrue(p.toString(), best >= last - 0.02);
			last = Math.max(last, best);
			for (Progression.Node n : st.nodes)
			{
				assertFalse(n.toString(), engine.cosmetic(n.item));
			}
		}
		Progression cape = a.progression("Melee", Slot.CAPE);
		assertTrue(cape.toString(), cape.steps.get(cape.steps.size() - 1).nodes.stream()
			.anyMatch(n -> n.item.page().startsWith("Infernal cape")));
		Progression doomWeapon = analyse(focus(Focus.View.RANGED, "Doom of Mokhaiotl"), "Armadyl crossbow")
			.progression("Ranged", Slot.WEAPON);
		assertTrue(doomWeapon.basis, doomWeapon.basis.contains("Wiki"));
		assertEquals("Wiki's best", doomWeapon.steps.get(doomWeapon.steps.size() - 1).label);
		for (Progression.Step st : p.steps)
		{
			assertTrue(st.toString(), st.nodes.stream().noneMatch(n -> n.item.name.contains("(bh")));
		}
	}

	@Test
	public void gearCanBeTriedOnAndItsDpsWorkedOut()
	{
		Analysis a = analyse(focus(Focus.View.MAGIC, null), "Trident of the Swamp", "Malediction ward");
		Analysis.Setup magic = a.setups.get(2);
		assertEquals("Magic", magic.style);
		Analysis.Fitting fit = a.fitting();
		assertEquals(magic.dps, fit.dps("Magic", magic.items), 1e-9);
		List<GearItem> withEye = fit.tryOn("Magic", magic.items, byName("Eye of Ayak (uncharged)"));
		assertTrue(withEye.toString(), withEye.contains(byName("Eye of Ayak (uncharged)")));
		assertFalse(withEye.contains(item("Trident of the Swamp")));
		assertTrue(fit.dps("Magic", withEye) > magic.dps);
		List<GearItem> shadow = fit.tryOn("Magic", magic.items, item("Tumeken's shadow"));
		assertFalse("a two-hander takes the shield off", shadow.contains(item("Malediction ward")));
		assertEquals(null, fit.tryOn("Magic", shadow, item("Malediction ward")));
	}

	@Test
	public void onASlayerTaskEveryStyleWearsTheSlayerHelmet()
	{
		String[] bank = {"Slayer helmet (i)", "Torva full helm", "Abyssal whip", "Masori mask (f)", "Twisted bow",
			"Dragon arrow", "Ancestral hat", "Kodai wand"};
		Analysis off = analyse(new Focus(Focus.View.OVERALL, Focus.Target.ANY, null, null, false, Focus.Weapon.ANY,
			null, null), bank);
		Analysis on = analyse(new Focus(Focus.View.OVERALL, Focus.Target.ANY, null, null, true, Focus.Weapon.ANY,
			null, null), bank);
		for (int i = 0; i < 3; i++)
		{
			Analysis.Setup st = on.setups.get(i);
			assertTrue(st.style + " " + st.items, st.items.contains(item("Slayer helmet (i)")));
			assertTrue(st.style, st.dps > off.setups.get(i).dps);
		}
	}

	@Test
	public void theWikisTiersPickYourSetupForTheMonster()
	{
		Analysis a = analyse(focus(Focus.View.RANGED, "Doom of Mokhaiotl"), "Scorching bow", "Dragon arrow",
			"Hunters' sunlight crossbow", "Moonlight antler bolts");
		Analysis.Setup ranged = a.setups.get(1);
		assertTrue(ranged.items.toString(), ranged.items.contains(item("Scorching bow")));
		assertTrue(ranged.items.toString(), ranged.items.contains(item("Dragon arrow")));
		double[] f = Dps.bonus(Dps.Style.RANGED, new Dps.Totals(set("Scorching bow"), Dps.Style.RANGED), combat(),
			ds.monster("Doom of Mokhaiotl"));
		assertArrayEquals(new double[]{1.3, 1.3}, f, 1e-9);
	}

	@Test
	public void monstersOnlySomeWeaponsCanHurt()
	{
		Analysis vyre = analyse(focus(Focus.View.MELEE, "Vyrewatch Sentinel"), "Noxious halberd", "Sunspear",
			"Osmumten's fang");
		assertTrue(vyre.setups.get(0).items.toString(), vyre.setups.get(0).items.contains(item("Sunspear")));
		Analysis noBane = analyse(focus(Focus.View.MELEE, "Vyrewatch Sentinel"), "Noxious halberd");
		assertEquals("only vampyrebane weapons hurt tier 3 vampyres", 0, noBane.setups.get(0).dps, 1e-9);
		Analysis kurask = analyse(focus(Focus.View.MELEE, "Kurask"), "Osmumten's fang", "Sunspear",
			"Leaf-bladed battleaxe");
		assertTrue(kurask.setups.get(0).items.toString(),
			kurask.setups.get(0).items.contains(item("Leaf-bladed battleaxe")));
		assertEquals("no broad ammo, no ranged damage", 0, analyse(focus(Focus.View.RANGED, "Kurask"),
			"Twisted bow", "Dragon arrow").setups.get(1).dps, 1e-9);
		assertFalse("a quest-area item", engine.obtainable(item("Spine")));
	}

	@Test
	public void voidIsTriedAsAWholeSet()
	{
		Analysis a = analyse(focus(Focus.View.RANGED, null), "Void ranger helm", "Elite void top",
			"Elite void robe", "Void knight gloves", "Black d'hide body", "Twisted bow", "Dragon arrow");
		List<GearItem> ranged = a.setups.get(1).items;
		assertTrue(ranged.toString(), ranged.contains(item("Elite void top")) && ranged.contains(item("Void ranger helm")));
	}

	@Test
	public void aFreeAmmoSlotTakesABlessing()
	{
		Analysis a = analyse(focus(Focus.View.MELEE, null), "Abyssal whip", "Rada's blessing 4");
		assertTrue(a.setups.get(0).items.toString(), a.setups.get(0).items.contains(item("Rada's blessing 4")));
		Analysis none = analyse(focus(Focus.View.MELEE, null), "Abyssal whip");
		assertTrue(none.upgrades.get("Melee").toString(), none.upgrades.get("Melee").stream()
			.anyMatch(u -> u.slot.equals("Ammo") && u.target.name.contains("blessing")));
		Analysis kree = analyse(focus(Focus.View.RANGED, "Kree'arra"), "Bow of Faerdhinen", "Unholy blessing",
			"Black chinchompa");
		List<GearItem> ranged = kree.setups.get(1).items;
		assertTrue(ranged.toString(), ranged.contains(item("Unholy blessing")));
		assertTrue(ranged.toString(), ranged.contains(item("Bow of Faerdhinen")));
	}

	@Test
	public void theCorporealBeastIsNoTaskAndOnlyCorpbaneStabsHitFully()
	{
		assertFalse(ds.monster("Corporeal Beast").task());
		assertTrue(ds.monster("Abyssal Sire").task());
		String[] bank = {"Slayer helmet (i)", "Torva full helm", "Abyssal whip", "Osmumten's fang", "Elite void top",
			"Elite void robe", "Void melee helm", "Void knight gloves", "Twisted bow", "Dragon arrow", "Masori mask (f)",
			"Ancestral hat", "Kodai wand"};
		Analysis a = analyse(new Focus(Focus.View.OVERALL, Focus.Target.ANY, "Corporeal Beast", null, true,
			Focus.Weapon.ANY, null, null), bank);
		for (Analysis.Setup st : a.setups)
		{
			assertFalse(st.style + " " + st.items, st.items.contains(item("Slayer helmet (i)")));
		}
		assertTrue(a.setups.get(0).items.toString(), a.setups.get(0).items.contains(item("Osmumten's fang")));
		Monster corp = ds.monster("Corporeal Beast");
		Combat c = combat();
		double whip = Dps.vs(Dps.Style.MELEE, set("Abyssal whip"), c, corp).dps;
		double whipElsewhere = Dps.vs(Dps.Style.MELEE, set("Abyssal whip"), c, ds.monster("Abyssal Sire")).dps;
		assertTrue(Dps.corpbane(item("Noxious halberd")) && Dps.corpbane(item("Zamorakian spear"))
			&& Dps.corpbane(item("Osmumten's fang")) && !Dps.corpbane(item("Dragon hasta"))
			&& !Dps.corpbane(item("Dragon hunter lance")) && !Dps.corpbane(item("Abyssal whip")));
		assertTrue(whip > 0 && whip < whipElsewhere);
	}

	@Test
	public void voidIsNeverWornByHalves()
	{
		// on task the slayer helmet beats the void helm: the top and robe then go too
		String[] bank = {"Slayer helmet (i)", "Elite void top", "Elite void robe", "Void ranger helm",
			"Void knight gloves", "Magic shortbow", "Amethyst arrow", "Black d'hide body", "Black d'hide chaps"};
		for (boolean task : new boolean[]{false, true})
		{
			List<GearItem> r = analyse(new Focus(Focus.View.RANGED, Focus.Target.ANY, "Abyssal demon", null, task,
				Focus.Weapon.ANY, null, null), bank).setups.get(1).items;
			long pieces = r.stream().filter(g -> g.hasTag("void-set")).count();
			assertTrue(task + " " + r, pieces == 0 || pieces == 4);
		}
	}

	@Test
	public void aThrownWeaponKeepsNoBoltsAndRadasBeatsAGodBlessing()
	{
		List<GearItem> r = analyse(focus(Focus.View.RANGED, "Vyrewatch Sentinel"), "Blisterwood stake",
			"Zaryte crossbow", "Ruby dragon bolts (e)", "Amethyst broad bolts", "Ancient blessing", "Rada's blessing 2")
			.setups.get(1).items;
		assertTrue(r.toString(), r.contains(item("Blisterwood stake")));
		assertFalse(r.toString(), r.contains(item("Ruby dragon bolts (e)")) || r.contains(item("Amethyst broad bolts")));
		assertTrue(r.toString(), r.contains(item("Rada's blessing 2")));
		List<GearItem> m = analyse(focus(Focus.View.MELEE, "Vyrewatch Sentinel"), "Sunspear", "Ancient blessing",
			"Rada's blessing 2").setups.get(0).items;
		assertTrue(m.toString(), m.contains(item("Rada's blessing 2")));
	}

	@Test
	public void kreearraFollowsTheWikisTankRingAndOffersChinchompas()
	{
		String[] bank = {"Twisted bow", "Dragon arrow", "Ring of suffering (i)", "Archers ring (i)", "Black chinchompa",
			"Blisterwood stake", "Amethyst broad bolts", "Avernic treads", "Armadyl d'hide boots"};
		List<GearItem> r = analyse(focus(Focus.View.RANGED, "Kree'arra"), bank).setups.get(1).items;
		assertTrue(r.toString(), r.contains(item("Ring of suffering (i)")));   // the Wiki: suffering (ri), then Venator
		assertTrue(r.toString(), r.contains(item("Avernic treads")));          // the Wiki: treads (max), then Armadyl
		assertEquals("Ring of suffering", Upgrades.family("Ring of suffering (ri)"));
		Analysis thrown = analyse(new Focus(Focus.View.RANGED, Focus.Target.ANY, "Kree'arra", null, false,
			Focus.Weapon.THROWN, null, null), bank);   // chinchompas are thrown
		assertTrue(thrown.setups.get(1).items.toString(), thrown.setups.get(1).items.contains(item("Black chinchompa")));
		assertFalse(thrown.setups.get(1).items.toString(), thrown.setups.get(1).items.contains(item("Blisterwood stake")));
		for (Upgrade u : thrown.upgrades.getOrDefault("Ranged", List.of()))
		{
			assertFalse(u.toString(), u.target.name.startsWith("Blisterwood") || u.target.name.contains("broad bolts"));
		}
	}

	@Test
	public void dizanasQuiverHoldsTheArrowsSoTheAmmoSlotTakesABlessing()
	{
		Analysis a = analyse(focus(Focus.View.RANGED, null), "Twisted bow", "Dragon arrow", "Dizana's quiver",
			"Ava's assembler", "Rada's blessing 4");
		List<GearItem> r = a.setups.get(1).items;
		assertTrue(r.toString(), r.contains(item("Dizana's quiver")) && r.contains(item("Dragon arrow"))
			&& r.contains(item("Rada's blessing 4")));
		List<GearItem> bare = new ArrayList<>(r);
		bare.remove(item("Rada's blessing 4"));
		assertEquals(a.fitting().dps("Ranged", bare), a.fitting().dps("Ranged", r), 1e-9);   // prayer only
		List<GearItem> ava = a.fitting().tryOn("Ranged", r, item("Ava's assembler"));
		assertTrue(ava.toString(), ava.contains(item("Dragon arrow")) && !ava.contains(item("Rada's blessing 4")));
		List<GearItem> back = a.fitting().tryOn("Ranged", ava, item("Dizana's quiver"));
		assertTrue(back.toString(), back.contains(item("Dragon arrow")) && back.contains(item("Rada's blessing 4")));
	}

	@Test
	public void voidGoesOnOnlyWhereTheWikiListsItAndRanksItHigh()
	{
		String[] bank = {"Toxic blowpipe", "Void ranger helm", "Elite void top", "Elite void robe", "Void knight gloves",
			"Masori body (f)", "Masori chaps (f)", "Crystal helm", "Barrows gloves", "Salve amulet(ei)", "Scorching bow"};
		// Cerberus's table has no void: Masori, as the Wiki has it
		List<GearItem> cerb = analyse(focus(Focus.View.RANGED, "Cerberus"), bank).setups.get(1).items;
		assertTrue(cerb.toString(), cerb.contains(item("Masori body (f)")) && !cerb.contains(item("Void ranger helm")));
		// Vorkath's crossbow table ranks void with Masori, above a crystal helm: the whole void set
		List<GearItem> vork = analyse(focus(Focus.View.RANGED, "Vorkath"), bank).setups.get(1).items;
		assertTrue(vork.toString(), vork.contains(item("Void ranger helm")) && vork.contains(item("Elite void top"))
			&& vork.contains(item("Void knight gloves")));
	}

	@Test
	public void aHalberdReachesWhatMeleeCantAndKaruulmBootsHoldUnderAnAttackStyle()
	{
		Analysis.Setup kree = analyse(focus(Focus.View.MELEE, "Kree'arra"), "Noxious halberd", "Osmumten's fang")
			.setups.get(0);
		assertTrue(kree.items.toString(), kree.dps > 0 && kree.items.contains(item("Noxious halberd")));
		assertEquals(0, analyse(focus(Focus.View.MELEE, "Kree'arra"), "Osmumten's fang").setups.get(0).dps, 1e-9);
		Analysis.Setup hydra = analyse(new Focus(Focus.View.MELEE, Focus.Target.ANY, "Alchemical Hydra", null, false,
			Focus.Weapon.STAB, null, null), Collections.emptySet(), "Osmumten's fang", "Avernic treads (max)",
			"Boots of Brimstone").setups.get(0);
		assertTrue(hydra.items.toString(), hydra.dps > 0 && hydra.items.contains(item("Boots of Brimstone")));
	}

	@Test
	public void eachSetupBringsTheWikisSpecialAttackWeaponWithItsLimits()
	{
		assertEquals(50, item("Dragon warhammer").specEnergy);
		assertNotNull(item("Dragon warhammer").specText);
		String[] bank = {"Osmumten's fang", "Avernic defender", "Elder maul", "Dragon warhammer", "Bandos godsword",
			"Sunspear"};
		Analysis.Setup corp = analyse(focus(Focus.View.MELEE, "Corporeal Beast"), bank).setups.get(0);
		assertEquals(item("Elder maul"), corp.spec);   // the Wiki's first pick at Corp
		Analysis.Spec maul = corp.specs.stream().filter(o -> o.item == corp.spec).findFirst().get();
		assertEquals(0, maul.tier);
		assertTrue(maul.note, maul.note.contains("Avernic defender comes off"));
		Analysis.Setup vyre = analyse(focus(Focus.View.MELEE, "Vyrewatch Sentinel"), bank).setups.get(0);
		assertTrue(vyre.specs.toString(), vyre.spec == null || !vyre.spec.name.equals("Dragon warhammer"));
		vyre.specs.stream().filter(o -> o.item.name.equals("Dragon warhammer")).findFirst()
			.ifPresent(o -> assertTrue(o.note, !o.usable && o.note.contains("Can't hurt")));
		Analysis.Setup any = analyse(focus(Focus.View.MELEE, null), bank).setups.get(0);
		assertNotNull(any.spec);
		assertFalse(any.specs.isEmpty());
	}

	@Test
	public void atKreearraTheTwistedBowShootsAndTheBlowpipeSpecs()
	{
		int[] tb = Dps.twistedBow(ds.monster("Kree'arra"));
		assertTrue(tb[0] > 100 && tb[1] > 150);   // Kree'arra's 200 magic: well over a plain bow
		Analysis.Setup r = analyse(focus(Focus.View.RANGED, "Kree'arra"), "Twisted bow", "Dragon arrow",
			"Toxic blowpipe", "Scorching bow", "Black chinchompa").setups.get(1);
		assertTrue(r.items.toString(), r.items.contains(item("Twisted bow")));
		assertEquals(item("Toxic blowpipe"), r.spec);
		r.specs.stream().filter(o -> o.item.name.equals("Scorching bow")).findFirst()
			.ifPresent(o -> assertFalse(o.toString(), o.usable));
	}

	@Test
	public void gearTheWikiDoesntListStaysWhenItsBetter()
	{
		// the Sire's ranged table lists rupture, fury, glory: an anguish isn't swapped for a glory
		List<GearItem> r = analyse(focus(Focus.View.RANGED, "Abyssal Sire"), "Twisted bow", "Dragon arrow",
			"Necklace of anguish", "Amulet of glory").setups.get(1).items;
		assertTrue(r.toString(), r.contains(item("Necklace of anguish")));
	}

	@Test
	public void diaryRewardsNeedTheirTierDone()
	{
		Set<String> hard = Set.of("Kourend & Kebos Easy", "Kourend & Kebos Medium", "Kourend & Kebos Hard");
		Analysis a = analyse(focus(Focus.View.MELEE, null), hard, "Abyssal whip");
		List<Upgrade> melee = a.upgrades.get("Melee");
		assertFalse(melee.toString(), melee.stream().anyMatch(u -> u.target.name.equals("Rada's blessing 4")));
		List<Upgrade> elite = analyse(focus(Focus.View.MELEE, null), Set.of("Kourend & Kebos Elite"), "Abyssal whip")
			.upgrades.get("Melee");
		assertTrue(elite.toString(), elite.stream().anyMatch(u -> u.target.name.equals("Rada's blessing 4")));
		assertEquals("Kourend & Kebos Elite", item("Rada's blessing 4").diary());
		assertEquals("Ardougne Hard", item("Ardougne cloak 3").diary());
		assertTrue(item("Morytania legs 4").sources.length > 0);   // a diary reward is free once its tier is done
	}

	@Test
	public void theKaruulmFloorNeedsHeatProofBootsUntilTheEliteDiary()
	{
		String[] bank = {"Twisted bow", "Dragon arrow", "Avernic treads", "Boots of Brimstone"};
		List<GearItem> without = analyse(focus(Focus.View.RANGED, "Alchemical Hydra"), Set.of(), bank).setups.get(1).items;
		assertTrue(without.toString(), without.contains(item("Boots of Brimstone")));
		List<GearItem> with = analyse(focus(Focus.View.RANGED, "Alchemical Hydra"), Set.of("Kourend & Kebos Elite"),
			bank).setups.get(1).items;
		assertTrue(with.toString(), with.contains(item("Avernic treads")));
		Analysis bare = analyse(focus(Focus.View.RANGED, "Alchemical Hydra"), Set.of(), "Twisted bow", "Dragon arrow");
		assertEquals(0, bare.setups.get(1).dps, 0);
		assertTrue(Monster.onHotFloor("Alchemical Hydra"));
		assertFalse(Monster.onHotFloor("Greater demon"));
	}

	@Test
	public void placesAndShortNamesFindTheirBosses()
	{
		assertEquals(List.of("Sol Heredit"), Places.find("colosseum"));
		assertEquals(List.of("TzKal-Zuk"), Places.find("Inferno"));
		assertEquals(List.of("TzTok-Jad"), Places.find("fight caves"));
		assertTrue(Places.find("cox").contains("Great Olm"));
		assertTrue(Places.find("toa").contains("Tumeken's Warden"));
		assertTrue(Places.find("gwd").contains("Kree'arra"));
		assertTrue(Places.find("caves").contains("TzTok-Jad"));
		for (String q : new String[]{"colosseum", "inferno", "jad", "cox", "tob", "toa", "gwd", "dks", "barrows", "dt2",
			"cg", "gauntlet", "titans", "moons", "wildy", "kq", "corp", "ggs", "nightmare"})
		{
			for (String m : Places.find(q))
			{
				assertNotNull(q + " names " + m + ", which isn't in the dataset", ds.monster(m));
			}
		}
	}

	@Test
	public void raidRoomMonstersAreFoundThroughTheirRaidOnly()
	{
		assertEquals("Chambers of Xeric", ds.monster("Skeletal Mystic").part());
		assertFalse(ds.monsterNames(false).contains("Skeletal Mystic"));
		assertFalse(ds.monsterNames(true).contains("Skeletal Mystic"));
		List<String> cox = Places.find("cox", ds.parts());
		assertTrue(cox.contains("Great Olm"));
		assertTrue(cox.contains("Skeletal Mystic"));
		assertTrue(cox.indexOf("Great Olm") < cox.indexOf("Skeletal Mystic"));   // bosses first
		assertTrue(Places.find("colosseum", ds.parts()).contains("Javelin Colossus"));
		assertTrue(Places.find("inferno", ds.parts()).contains("Jal-Zek"));
		for (List<String> names : ds.parts().values())
		{
			for (String m : names)
			{
				assertNotNull(m, ds.monster(m));
			}
		}
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------

	private static Focus focus(Focus.View v, String monster)
	{
		return new Focus(v, Focus.Target.ANY, monster, null, null);
	}

	private static Analysis analyse(Focus f, String... bank)
	{
		return analyse(f, null, bank);
	}

	/** With the diary tiers you've done (null: not known). */
	private static Analysis analyse(Focus f, Set<String> diaries, String... bank)
	{
		int[] ids = new int[bank.length], q = new int[bank.length];
		for (int i = 0; i < bank.length; i++)
		{
			ids[i] = item(bank[i]).id;
			q[i] = bank[i].contains("arrow") || bank[i].contains("bolts") ? 1000 : 1;
		}
		return engine.analyse(new PlayerState(AccountType.MAIN, levels(), Combat.PIETY | Combat.RIGOUR | Combat.AUGURY,
			null, diaries), ids, q, Collections.emptySet(), prices(), Limits.NONE, f);
	}

	/** Every tradeable at twice its alch value. */
	private static Prices prices()
	{
		List<Integer> l = new ArrayList<>();
		for (int i = 0; i < ds.size(); i++)
		{
			if (ds.at(i).tradeable)
			{
				l.add(i);
			}
		}
		int[] ids = new int[l.size()], gp = new int[l.size()];
		for (int k = 0; k < ids.length; k++)
		{
			ids[k] = ds.at(l.get(k)).id;
			gp[k] = Math.max(1, ds.at(l.get(k)).alch * 2);
		}
		return Prices.of(ids, gp, gp);
	}

	private static int[] levels()
	{
		int[] lv = new int[Skills.NAMES.length];
		Arrays.fill(lv, 99);
		return lv;
	}

	private static Combat combat()
	{
		return new Combat(new PlayerState(AccountType.MAIN, levels(), Combat.PIETY | Combat.RIGOUR | Combat.AUGURY));
	}

	/** The item on its own Wiki page by that name. */
	private static GearItem item(String name)
	{
		for (int i = 0; i < ds.size(); i++)
		{
			if (ds.at(i).name.equals(name) && ds.at(i).page().equals(name))
			{
				return ds.at(i);
			}
		}
		return byName(name);
	}

	private static GearItem byName(String name)
	{
		for (int i = 0; i < ds.size(); i++)
		{
			if (ds.at(i).name.equals(name))
			{
				return ds.at(i);
			}
		}
		throw new AssertionError("no item " + name);
	}

	private static GearItem[] set(String... names)
	{
		GearItem[] s = new GearItem[Slot.values().length];
		for (String n : names)
		{
			GearItem g = item(n);
			s[(g.slot == Slot.TWO_HANDED ? Slot.WEAPON : g.slot).ordinal()] = g;
		}
		return s;
	}
}
