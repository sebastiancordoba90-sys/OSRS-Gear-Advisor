package com.gearadvisor.ui;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Slot;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;

/**
 * Your setup laid out like the in-game equipment tab. A green arrow marks a slot with an upgrade; the chosen slot has
 * an orange frame. Clicking a slot picks it.
 */
final class EquipmentGrid extends JPanel
{
	private static final int CELL = 44;
	/** Slot, row, column, as on the equipment tab. */
	private static final Object[][] LAYOUT = {
		{Slot.HEAD, 0, 1}, {Slot.CAPE, 1, 0}, {Slot.NECK, 1, 1}, {Slot.AMMO, 1, 2}, {Slot.WEAPON, 2, 0},
		{Slot.BODY, 2, 1}, {Slot.SHIELD, 2, 2}, {Slot.LEGS, 3, 1}, {Slot.HANDS, 4, 0}, {Slot.FEET, 4, 1},
		{Slot.RING, 4, 2},
	};
	/** The key worn() files quivered arrows or bolts under (no cell shows a two-hander's own slot). */
	static final Slot QUIVER = Slot.TWO_HANDED;

	/**
	 * @param worn      what sits in each slot (a two-hander in WEAPON)
	 * @param upgrades  slots that have an upgrade
	 * @param selected  the slot whose ladder is showing, or null
	 * @param pick      called with the clicked slot
	 */
	EquipmentGrid(ItemManager items, Map<Slot, GearItem> worn, Set<Slot> upgrades, Slot selected, Consumer<Slot> pick)
	{
		super(new GridBagLayout());
		setOpaque(false);
		setAlignmentX(LEFT_ALIGNMENT);
		GridBagConstraints c = new GridBagConstraints();
		c.insets = new Insets(2, 2, 2, 2);
		for (Object[] l : LAYOUT)
		{
			Slot slot = (Slot) l[0];
			c.gridy = (int) l[1];
			c.gridx = (int) l[2];
			add(cell(items, slot, slot.label(), worn.get(slot), upgrades.contains(slot), slot == selected, pick), c);
		}
		GearItem cape = worn.get(Slot.CAPE);
		if (cape != null && cape.name.startsWith("Dizana's quiver"))
		{   // as in game: the quiver's own ammo cell, right of the head; it opens the ammo slot
			c.gridy = 0;
			c.gridx = 2;
			add(cell(items, Slot.AMMO, "Quiver", worn.get(QUIVER), upgrades.contains(Slot.AMMO),
				Slot.AMMO == selected, pick), c);
		}
		setMaximumSize(new Dimension(Integer.MAX_VALUE, getPreferredSize().height));
	}

	private static JPanel cell(ItemManager items, Slot slot, String label, GearItem g, boolean upgrade,
		boolean selected, Consumer<Slot> pick)
	{
		JPanel p = new JPanel(new BorderLayout())
		{
			@Override
			protected void paintChildren(Graphics gr)
			{
				super.paintChildren(gr);
				if (upgrade)
				{   // a small green up-arrow in the top-right corner
					Graphics2D g2 = (Graphics2D) gr;
					g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
					int x = getWidth() - 11, y = 2;
					g2.setColor(new Color(0, 0, 0, 160));
					g2.fillPolygon(new int[]{x - 1, x + 5, x + 11}, new int[]{y + 9, y - 1, y + 9}, 3);
					g2.setColor(Look.GAIN);
					g2.fillPolygon(new int[]{x, x + 5, x + 10}, new int[]{y + 8, y, y + 8}, 3);
				}
			}
		};
		Dimension d = new Dimension(CELL, CELL);
		p.setPreferredSize(d);
		p.setMinimumSize(d);
		p.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		p.setBorder(BorderFactory.createLineBorder(selected ? Look.ACCENT : ColorScheme.MEDIUM_GRAY_COLOR,
			selected ? 2 : 1));
		if (g != null)
		{
			p.add(Look.icon(items, g.id), BorderLayout.CENTER);
			p.setToolTipText(g.name + (upgrade ? " · upgrade available" : ""));
		}
		else
		{
			JLabel empty = new JLabel(label, SwingConstants.CENTER);
			empty.setFont(Look.small());
			empty.setForeground(ColorScheme.MEDIUM_GRAY_COLOR);
			p.add(empty, BorderLayout.CENTER);
			p.setToolTipText(label + ": empty" + (upgrade ? " · upgrade available" : ""));
		}
		p.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		p.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseReleased(MouseEvent e)
			{   // not mouseClicked: Swing drops a click when the mouse moves a pixel between press and release
				if (e.getButton() == MouseEvent.BUTTON1 && p.contains(e.getPoint()))
				{
					pick.accept(slot);
				}
			}
		});
		return p;
	}

	/**
	 * Places a setup's items in their cells: two-handers in the weapon cell; with Dizana's quiver on, its arrows or
	 * bolts under QUIVER and any blessing in the ammo cell.
	 */
	static Map<Slot, GearItem> worn(Iterable<GearItem> items)
	{
		Map<Slot, GearItem> out = new EnumMap<>(Slot.class);
		for (GearItem g : items)
		{
			out.put(g.slot == Slot.TWO_HANDED ? Slot.WEAPON : g.slot, g);
		}
		GearItem cape = out.get(Slot.CAPE);
		if (cape != null && cape.name.startsWith("Dizana's quiver"))
		{
			GearItem projectile = null, bless = null;
			for (GearItem g : items)
			{
				if (g.slot == Slot.AMMO)
				{
					if (blessing(g))
					{
						bless = g;
					}
					else
					{
						projectile = g;
					}
				}
			}
			out.remove(Slot.AMMO);
			if (projectile != null)
			{
				out.put(QUIVER, projectile);
			}
			if (bless != null)
			{
				out.put(Slot.AMMO, bless);
			}
		}
		return out;
	}

	static boolean blessing(GearItem g)
	{
		return g.prayer > 0 && g.rstr == 0 && g.atk[GearItem.RANGED] <= 0;
	}
}
