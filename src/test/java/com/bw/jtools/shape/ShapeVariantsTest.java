package com.bw.jtools.shape;

import com.bw.jtools.svg.SVGConverter;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ShapeVariantsTest
{
	private static final String SVG = "" +
			"<svg xmlns='http://www.w3.org/2000/svg' width='20' height='20'>" +
			"  <g id='btn'>" +
			"    <rect id='btn.normal' x='0' y='0' width='10' height='10' fill='#ff0000'/>" +
			"    <rect id='btn.hover' x='0' y='0' width='10' height='10' fill='#00ff00'/>" +
			"    <rect id='btn.pressed' x='0' y='0' width='12' height='12' fill='#0000ff'/>" +
			"  </g>" +
			"  <circle id='other' cx='15' cy='15' r='3' fill='#000000'/>" +
			"</svg>";

	private static int pixel(AbstractShape root, int x, int y)
	{
		BufferedImage img = new BufferedImage(20, 20, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		Context ctx = new Context(g);
		try
		{
			root.paint(ctx);
		}
		finally
		{
			ctx.dispose();
			g.dispose();
		}
		return img.getRGB(x, y) & 0xFFFFFF;
	}

	@Test
	public void defaultVariantIsVisible() throws Exception
	{
		AbstractShape root = SVGConverter.convert(SVG);
		ShapeVariants v = new ShapeVariants(root);

		assertEquals(Arrays.asList("btn"), Arrays.asList(v.getTargets().toArray()));
		assertEquals(Arrays.asList("normal", "hover", "pressed"), Arrays.asList(v.getVariants("btn").toArray()));
		assertEquals("normal", v.getActive("btn"));
		assertTrue(root.getShapeById("btn.normal").isVisible());
		assertFalse(root.getShapeById("btn.hover").isVisible());
		assertFalse(root.getShapeById("btn.pressed").isVisible());
		assertEquals(0xff0000, pixel(root, 5, 5));
	}

	@Test
	public void selectWithFallback() throws Exception
	{
		AbstractShape root = SVGConverter.convert(SVG);
		ShapeVariants v = new ShapeVariants(root);

		assertTrue(v.select("btn", "selected-pressed", "pressed", "selected"));
		assertEquals("pressed", v.getActive("btn"));
		assertEquals(0x0000ff, pixel(root, 5, 5));

		// Same variant again: no change.
		assertFalse(v.select("btn", "pressed"));

		// Nothing matches: default.
		assertTrue(v.select("btn", "selected"));
		assertEquals("normal", v.getActive("btn"));
		assertEquals(0xff0000, pixel(root, 5, 5));

		assertFalse(v.select("unknown", "pressed"));
		assertNull(v.getActive("unknown"));
	}

	@Test
	public void boundsDontChange() throws Exception
	{
		AbstractShape root = SVGConverter.convert(SVG);
		ShapeVariants v = new ShapeVariants(root);
		Rectangle2D before = root.getTransformedBounds();
		v.select("btn", "hover");
		assertEquals(before, root.getTransformedBounds());
	}

	@Test
	public void customPatternWithoutDefault() throws Exception
	{
		String svg = "" +
				"<svg xmlns='http://www.w3.org/2000/svg' width='20' height='20'>" +
				"  <rect id='a--off' x='0' y='0' width='10' height='10' fill='#ff0000'/>" +
				"  <rect id='a--on' x='0' y='0' width='10' height='10' fill='#00ff00'/>" +
				"  <rect id='plain.dot' x='10' y='10' width='5' height='5' fill='#0000ff'/>" +
				"</svg>";
		AbstractShape root = SVGConverter.convert(svg);
		ShapeVariants v = new ShapeVariants(root, Pattern.compile("(.+)--(.+)"), null);

		assertEquals(Arrays.asList("a"), Arrays.asList(v.getTargets().toArray()));
		// No default variant: the first one is used.
		assertEquals("off", v.getActive("a"));
		v.select("a", "on");
		assertEquals(0x00ff00, pixel(root, 5, 5));
		// Ids not matching the pattern are not touched.
		assertTrue(root.getShapeById("plain.dot").isVisible());
	}
}
