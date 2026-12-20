package com.gearadvisor.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/** Colours, sizes and the small pieces every tab is built from: item icons, cards, chips, wrapped text. */
final class Look
{
	private Look()
	{
	}

	/** Usable width inside the sidebar, after its borders and the scrollbar. */
	static final int WIDTH = PluginPanel.PANEL_WIDTH - PluginPanel.SCROLLBAR_WIDTH;
	/** Item icons are 36×32 in the game. */
	static final int ICON_W = 36, ICON_H = 32;

	static final Color CARD = ColorScheme.DARKER_GRAY_COLOR;
	static final Color CARD_HOVER = ColorScheme.DARKER_GRAY_HOVER_COLOR;
	static final Color TEXT = ColorScheme.TEXT_COLOR;
	static final Color MUTED = new Color(0x9a9a9a);
	static final Color GAIN = new Color(0x7fc97f);
	static final Color OK = new Color(0x5fb85f);
	static final Color MAYBE = new Color(0xe0b040);
	static final Color NO = new Color(0xe06666);
	static final Color ACCENT = ColorScheme.BRAND_ORANGE;

	/** A game item's icon, loaded when the client has it (blank until then). */
	static JLabel icon(ItemManager items, int itemId)
	{
		JLabel l = new JLabel();
		l.setHorizontalAlignment(SwingConstants.CENTER);
		Dimension d = new Dimension(ICON_W, ICON_H);
		l.setPreferredSize(d);
		l.setMinimumSize(d);
		l.setMaximumSize(d);
		if (itemId > 0 && items != null)
		{
			items.getImage(itemId).addTo(l);
		}
		return l;
	}

	/**
	 * Text that wraps at the given width (screen pixels) instead of widening the sidebar. Swing's HTML counts a CSS px
	 * as 4/3 of a screen pixel, so the CSS width is three quarters of it.
	 */
	static JLabel text(String html, int width, Color color, boolean small)
	{
		JLabel l = new JLabel("<html><div style='width:" + width * 3 / 4 + "px'>" + html + "</div></html>");
		l.setForeground(color);
		l.setFont(small ? FontManager.getRunescapeSmallFont() : FontManager.getRunescapeFont());
		return l;
	}

	static JLabel bold(String s, Color color)
	{
		JLabel l = new JLabel(s);
		l.setForeground(color);
		l.setFont(FontManager.getRunescapeBoldFont());
		return l;
	}

	/** A section title with a little air above it. */
	static JComponent heading(String s)
	{
		JLabel l = bold(s, Color.WHITE);
		l.setBorder(BorderFactory.createEmptyBorder(10, 0, 4, 0));
		l.setAlignmentX(JComponent.LEFT_ALIGNMENT);
		return l;
	}

	/** A dim one-line explanation. */
	static JComponent hint(String s)
	{
		JLabel l = text(escape(s), WIDTH - 12, MUTED, true);
		l.setBorder(BorderFactory.createEmptyBorder(2, 0, 4, 0));
		l.setAlignmentX(JComponent.LEFT_ALIGNMENT);
		return l;
	}

	/** A vertical stack that keeps its children left-aligned. */
	static JPanel column(Color background)
	{
		JPanel p = new JPanel();
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		if (background == null)
		{
			p.setOpaque(false);
		}
		else
		{
			p.setBackground(background);
		}
		p.setAlignmentX(JComponent.LEFT_ALIGNMENT);
		return p;
	}

	/** A dark card with a coloured stripe on its left edge (green: can do now, amber: with sales, red: not yet). */
	static JPanel card(Color stripe)
	{
		JPanel p = new JPanel(new BorderLayout(6, 0));
		p.setBackground(CARD);
		p.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 3, 0, 0, stripe == null ? CARD : stripe),
			BorderFactory.createEmptyBorder(5, 5, 5, 5)));
		p.setAlignmentX(JComponent.LEFT_ALIGNMENT);
		return p;
	}

	/** Space between cards. */
	static JComponent gap(int h)
	{
		JPanel p = new JPanel();
		p.setOpaque(false);
		Dimension d = new Dimension(1, h);
		p.setPreferredSize(d);
		p.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
		p.setAlignmentX(JComponent.LEFT_ALIGNMENT);
		return p;
	}

	/** Stops a BoxLayout child from stretching taller than it needs, and keeps it on the left edge. */
	static <T extends JComponent> T fit(T c)
	{
		c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
		c.setAlignmentX(JComponent.LEFT_ALIGNMENT);
		return c;
	}

	static String hex(Color c)
	{
		return String.format("#%06x", c.getRGB() & 0xffffff);
	}

	static String escape(String s)
	{
		return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	static Font small()
	{
		return FontManager.getRunescapeSmallFont();
	}
}
