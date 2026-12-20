package com.gearadvisor.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/** Draws the sidebar icon in code, so the jar ships no image files. */
public final class Icons
{
	private Icons()
	{
	}

	public static BufferedImage nav()
	{
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		int[] xs = {2, 14, 14, 8, 2};
		int[] ys = {2, 2, 9, 15, 9};
		g.setColor(new Color(0xC8A24A));
		g.fillPolygon(xs, ys, 5);
		g.setColor(new Color(0x3A2F12));
		g.drawPolygon(xs, ys, 5);
		g.fillRect(7, 4, 2, 8);
		g.fillRect(5, 6, 6, 2);
		g.dispose();
		return img;
	}
}
