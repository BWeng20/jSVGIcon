package com.bw.jtools.shape;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Optional support for variants: alternative versions of a part of a drawing, of which only one is visible.<br>
 * Variants are found by their id, using a regular expression that gives the name of the "target"
 * (the part that has variants) and the name of the variant. With the default pattern the ids look like this:
 * <pre>
 * &lt;g id="play"&gt;
 *   &lt;g id="play.normal"&gt;  ... &lt;/g&gt;
 *   &lt;g id="play.hover"&gt;   ... &lt;/g&gt;
 *   &lt;g id="play.pressed"&gt; ... &lt;/g&gt;
 * &lt;/g&gt;
 * </pre>
 * After creation, only the default variant of each target is visible (or the first one, if there is no
 * default variant). Use {@link #select(String, String...)} to switch.<br>
 * Hidden variants still count for the bounds, so switching doesn't change the layout.<br>
 * The shapes are changed directly, so a converted shape should be used by only one ShapeVariants instance.
 * Not thread-safe, use it from the thread that paints.
 */
public final class ShapeVariants
{
	/**
	 * Default pattern: "target.variant". The variant is the part after the last dot.
	 */
	public static final Pattern DEFAULT_PATTERN = Pattern.compile("^(?<target>.+)\\.(?<variant>[^.]+)$");

	/**
	 * Default name of the variant that is visible at start and used as fallback.
	 */
	public static final String DEFAULT_VARIANT = "normal";

	private static final class Variant
	{
		final AbstractShape shape_;
		/**
		 * Groups with filters above the variant. Their buffers need to be refreshed if the variant is switched.
		 */
		final List<ShapeGroup> filteredParents_;

		Variant(AbstractShape shape, List<ShapeGroup> filteredParents)
		{
			shape_ = shape;
			filteredParents_ = filteredParents;
		}
	}

	private static final class Target
	{
		final Map<String, Variant> variants_ = new LinkedHashMap<>();
		String active_;
	}

	private final Map<String, Target> targets_ = new LinkedHashMap<>();
	private final String defaultVariant_;

	/**
	 * Scans the shapes for variants with {@link #DEFAULT_PATTERN} and {@link #DEFAULT_VARIANT}.
	 *
	 * @param root The converted shapes.
	 */
	public ShapeVariants(AbstractShape root)
	{
		this(root, DEFAULT_PATTERN, DEFAULT_VARIANT);
	}

	/**
	 * Scans the shapes for variants.
	 *
	 * @param root           The converted shapes.
	 * @param pattern        Pattern for the ids. If it has the named groups "target" and "variant" they are used,
	 *                       otherwise group 1 is the target and group 2 the variant.
	 *                       Ids that don't match are no variants.
	 * @param defaultVariant Name of the variant that is visible at start and used as fallback. Can be null.
	 */
	public ShapeVariants(AbstractShape root, Pattern pattern, String defaultVariant)
	{
		defaultVariant_ = defaultVariant;
		scan(root, pattern, new ArrayDeque<>());
		reset();
	}

	/**
	 * Gets a named group, or the numbered group if the pattern has no group with this name.
	 */
	private static String group(Matcher m, String name, int index)
	{
		try
		{
			return m.group(name);
		}
		catch (IllegalArgumentException e)
		{
			return m.groupCount() >= index ? m.group(index) : null;
		}
	}

	private void scan(AbstractShape shape, Pattern pattern, Deque<ShapeGroup> filteredParents)
	{
		if (shape.id_ != null && !shape.id_.isEmpty())
		{
			Matcher m = pattern.matcher(shape.id_);
			if (m.matches())
			{
				String target = group(m, "target", 1);
				String variant = group(m, "variant", 2);
				if (target != null && variant != null)
				{
					Target t = targets_.get(target);
					if (t == null)
					{
						t = new Target();
						targets_.put(target, t);
					}
					if (!t.variants_.containsKey(variant))
						t.variants_.put(variant, new Variant(shape, new ArrayList<>(filteredParents)));
				}
			}
		}
		if (shape instanceof ShapeGroup)
		{
			ShapeGroup g = (ShapeGroup) shape;
			if (g.filter_ != null)
				filteredParents.push(g);
			for (AbstractShape c : g.shapes_)
				scan(c, pattern, filteredParents);
			if (g.filter_ != null)
				filteredParents.pop();
		}
	}

	/**
	 * @return The names of all targets, in document order.
	 */
	public Set<String> getTargets()
	{
		return Collections.unmodifiableSet(targets_.keySet());
	}

	/**
	 * @param target The target.
	 * @return The variant names of the target in document order, empty if the target is unknown.
	 */
	public Set<String> getVariants(String target)
	{
		Target t = targets_.get(target);
		return t == null ? Collections.<String>emptySet() : Collections.unmodifiableSet(t.variants_.keySet());
	}

	/**
	 * @return The shape of a variant, null if it doesn't exist.
	 */
	public AbstractShape getVariant(String target, String variant)
	{
		Target t = targets_.get(target);
		Variant v = t == null ? null : t.variants_.get(variant);
		return v == null ? null : v.shape_;
	}

	/**
	 * @return The name of the visible variant, null if the target is unknown.
	 */
	public String getActive(String target)
	{
		Target t = targets_.get(target);
		return t == null ? null : t.active_;
	}

	/**
	 * Gets the variant that is used if none of the requested variants exists:
	 * the default variant or, if the target has none, the first variant.
	 *
	 * @return The variant name, null if the target is unknown.
	 */
	public String getDefault(String target)
	{
		Target t = targets_.get(target);
		if (t == null)
			return null;
		if (defaultVariant_ != null && t.variants_.containsKey(defaultVariant_))
			return defaultVariant_;
		return t.variants_.keySet().iterator().next();
	}

	/**
	 * Shows one variant of a target and hides the others.
	 *
	 * @param target     The target.
	 * @param candidates Variant names in order of preference, e.g. "selected-pressed", "pressed", "selected".
	 *                   The first existing one is used, if none exists the default (see {@link #getDefault(String)}).
	 * @return true if the visible variant changed.
	 */
	public boolean select(String target, String... candidates)
	{
		Target t = targets_.get(target);
		if (t == null)
			return false;
		String chosen = null;
		if (candidates != null)
		{
			for (String c : candidates)
			{
				if (c != null && t.variants_.containsKey(c))
				{
					chosen = c;
					break;
				}
			}
		}
		if (chosen == null)
			chosen = getDefault(target);
		if (chosen.equals(t.active_))
			return false;
		activate(t, chosen);
		return true;
	}

	/**
	 * Shows the default variant of all targets.
	 */
	public void reset()
	{
		for (Map.Entry<String, Target> e : targets_.entrySet())
			activate(e.getValue(), getDefault(e.getKey()));
	}

	private void activate(Target t, String variant)
	{
		Map<ShapeGroup, Boolean> invalidate = new HashMap<>();
		for (Map.Entry<String, Variant> e : t.variants_.entrySet())
		{
			Variant v = e.getValue();
			boolean visible = e.getKey().equals(variant);
			if (v.shape_.isVisible() != visible)
			{
				v.shape_.setVisible(visible);
				for (ShapeGroup g : v.filteredParents_)
					invalidate.put(g, Boolean.TRUE);
			}
		}
		for (ShapeGroup g : invalidate.keySet())
			g.invalidateBuffers();
		t.active_ = variant;
	}
}
