package org.mtr.mod.render;

import org.mtr.core.data.RailMath;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.MathHelper;
import org.mtr.mapping.holder.Vector3d;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.Init;
import org.mtr.mod.data.IGui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** World-space rail samples shared by frames. Each drawing pass supplies its own camera and light. */
public final class RailRenderGeometry {

	// Bound retained memory even when a resource pack requests a very small repeat interval.
	private static final int MAX_CACHED_SAMPLES = 8192;
	private final RailMath railMath;
	private final List<Samples> paths = new ArrayList<>();
	private final int cacheLimit;
	private int usedSamples;
	private int usedPlacements;

	public RailRenderGeometry(RailMath railMath) {
		this(railMath, MAX_CACHED_SAMPLES);
	}

	private RailRenderGeometry(RailMath railMath, int cacheLimit) {
		this.railMath = railMath;
		this.cacheLimit = cacheLimit;
	}

	public static RailRenderGeometry preview(RailMath railMath) {
		return new RailRenderGeometry(railMath, 0);
	}

	public void clear() {
		paths.clear();
		usedSamples = 0;
		usedPlacements = 0;
	}

	Samples samples(double interval, float radius1, float radius2) {
		for (final Samples path : paths) {
			if (Double.compare(path.interval, interval) == 0 && Float.compare(path.radius1, radius1) == 0 && Float.compare(path.radius2, radius2) == 0) {
				return path;
			}
		}
		// RailMath rounds the two horizontal lengths separately before applying the repeat interval.
		final double estimate = (railMath.getLength() + 1) / (interval > 0 ? interval : 0.5) + 4;
		final boolean retain = estimate <= cacheLimit - usedSamples;
		final Samples path = new Samples(interval, radius1, radius2, retain);
		if (!retain) {
			return path;
		}
		railMath.render(path::add, interval, radius1, radius2);
		usedSamples += path.segments.size();
		paths.add(path);
		return path;
	}

	final class Samples {

		private static final int SPAN_SIZE = 32;
		private final double interval;
		private final float radius1, radius2;
		private final boolean retained;
		private final List<Segment> segments = new ArrayList<>();
		private final List<Span> spans = new ArrayList<>();
		private final List<ModelPlacements> placements = new ArrayList<>();

		private Samples(double interval, float radius1, float radius2, boolean retained) {
			this.interval = interval;
			this.radius1 = radius1;
			this.radius2 = radius2;
			this.retained = retained;
		}

		private void add(double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y1, double y2) {
			final int index = segments.size();
			if (index % SPAN_SIZE == 0) {
				spans.add(new Span());
			}
			spans.get(index / SPAN_SIZE).include(x1, y1, z1);
			segments.add(new Segment(index, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2));
		}

		void forEachVisible(View view, Consumer<Segment> draw) {
			if (!retained) {
				railMath.render((x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> {
					if (view.canSee(x1, y1, z1)) {
						draw.accept(new Segment(-1, x1, z1, x2, z2, x3, z3, x4, z4, y1, y2));
					}
				}, interval, radius1, radius2);
				return;
			}
			for (int group = 0; group < spans.size(); group++) {
				if (view.canSee(spans.get(group))) {
					final int start = group * SPAN_SIZE;
					final int end = Math.min(start + SPAN_SIZE, segments.size());
					for (int i = start; i < end; i++) {
						final Segment segment = segments.get(i);
						if (view.canSee(segment.x1, segment.y1, segment.z1)) {
							draw.accept(segment);
						}
					}
				}
			}
		}

		List<Segment> visibleSegments(View view) {
			final List<Segment> visible = new ArrayList<>();
			forEachVisible(view, visible::add);
			return visible;
		}

		void forEachVisibleModel(View view, double yOffset, boolean flipped, BiConsumer<Segment, StoredMatrixTransformations> draw) {
			ModelPlacements placement = null;
			for (final ModelPlacements existing : placements) {
				if (Double.compare(existing.yOffset, yOffset) == 0 && existing.flipped == flipped) {
					placement = existing;
					break;
				}
			}
			if (placement == null) {
				final boolean cache = retained && segments.size() <= cacheLimit - usedPlacements;
				placement = new ModelPlacements(yOffset, flipped, cache ? segments.size() : 0);
				if (cache) {
					placements.add(placement);
					usedPlacements += segments.size();
				}
			}
			final ModelPlacements selected = placement;
			forEachVisible(view, segment -> draw.accept(segment, selected.get(segment)));
		}
	}

	static final class Segment {

		private final int index;
		final double x1, z1, x2, z2, x3, z3, x4, z4, y1, y2;
		private BlockPos lightPosition;

		private Segment(int index, double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y1, double y2) {
			this.index = index;
			this.x1 = x1;
			this.z1 = z1;
			this.x2 = x2;
			this.z2 = z2;
			this.x3 = x3;
			this.z3 = z3;
			this.x4 = x4;
			this.z4 = z4;
			this.y1 = y1;
			this.y2 = y2;
		}

		BlockPos lightPosition() {
			if (lightPosition == null) {
				lightPosition = Init.newBlockPos(x1, y1 + 0.1, z1);
			}
			return lightPosition;
		}

		void draw(GraphicsHolder graphics, Vector3d offset, double height, float u1, float v1, float u2, float v2, int color, int light, boolean signal) {
			// Subtract the camera in double precision before converting to floats.
			final float ax = (float) (x1 - offset.getXMapped());
			final float bx = (float) (x2 - offset.getXMapped());
			final float cx = (float) (x3 - offset.getXMapped());
			final float dx = (float) (x4 - offset.getXMapped());
			final float ay = (float) (y1 + height - offset.getYMapped());
			final float by = (float) (y1 + height + IGui.SMALL_OFFSET - offset.getYMapped());
			final float cy = (float) (y2 + height - offset.getYMapped());
			final float dy = (float) (y2 + height + IGui.SMALL_OFFSET - offset.getYMapped());
			final float az = (float) (z1 - offset.getZMapped());
			final float bz = (float) (z2 - offset.getZMapped());
			final float cz = (float) (z3 - offset.getZMapped());
			final float dz = (float) (z4 - offset.getZMapped());
			if ((Object) graphics instanceof RailQuadBuffer && ((RailQuadBuffer) (Object) graphics).mtr$drawRail(
					ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz, u1, v1, u2, v2, color, light, signal)) {
				return;
			}
			graphics.drawTextureInWorld(ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz, u1, v1, u2, v2, Direction.UP, color, light);
			if (signal) {
				graphics.drawTextureInWorld(dx, dy, dz, cx, cy, cz, bx, by, bz, ax, ay, az, u1, v1, u2, v2, Direction.UP, color, light);
			} else {
				graphics.drawTextureInWorld(bx, by, bz, ax, ay, az, dx, dy, dz, cx, cy, cz, u1, v1, u2, v2, Direction.UP, color, light);
			}
		}
	}

	private static final class ModelPlacements {

		private final double yOffset;
		private final boolean flipped;
		private final StoredMatrixTransformations[] transforms;

		private ModelPlacements(double yOffset, boolean flipped, int size) {
			this.yOffset = yOffset;
			this.flipped = flipped;
			transforms = new StoredMatrixTransformations[size];
		}

		private StoredMatrixTransformations get(Segment segment) {
			StoredMatrixTransformations transform = transforms.length == 0 ? null : transforms[segment.index];
			if (transform == null) {
				final double dx = segment.x3 - segment.x1;
				final double dz = segment.z3 - segment.z1;
				final double yaw = Math.atan2(dz, dx);
				final double pitch = Math.atan2(segment.y2 - segment.y1, Math.sqrt(dx * dx + dz * dz));
				final float rotateY = (float) (Math.PI / 2 - yaw + (flipped ? Math.PI : 0));
				final float rotateX = (float) (Math.PI - pitch * (flipped ? -1 : 1));
				final float rotateZ = (float) ((segment.x1 * segment.z1) % 10) / 100;
				transform = new StoredMatrixTransformations((segment.x1 + segment.x3) / 2, (segment.y1 + segment.y2) / 2 + yOffset, (segment.z1 + segment.z3) / 2);
				transform.add(graphics -> {
					if ((Object) graphics instanceof RailQuadBuffer) {
						((RailQuadBuffer) (Object) graphics).mtr$rotateRail(rotateY, rotateX);
					} else {
						graphics.rotateYRadians(rotateY);
						graphics.rotateXRadians(rotateX);
					}
					graphics.rotateZDegrees(rotateZ);
				});
				if (transforms.length > 0) {
					transforms[segment.index] = transform;
				}
			}
			return transform;
		}
	}

	private static final class Span {

		private double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
		private double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
		private boolean nonFinite;

		// The existing visibility test uses each sample's first vertex, including the lateral offset.
		private void include(double x, double y, double z) {
			if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
				nonFinite = true;
				return;
			}
			minX = Math.min(minX, x);
			minY = Math.min(minY, y);
			minZ = Math.min(minZ, z);
			maxX = Math.max(maxX, x);
			maxY = Math.max(maxY, y);
			maxZ = Math.max(maxZ, z);
		}
	}

	static final class View {

		private final double x, y, z;
		private final float sinYaw, cosYaw, sinPitch, cosPitch;
		private final int distance;

		View(double x, double y, double z, float yawDegrees, float pitchDegrees, int distance) {
			this.x = x;
			this.y = y;
			this.z = z;
			final float yaw = (float) Math.toRadians(yawDegrees);
			final float pitch = (float) Math.toRadians(pitchDegrees);
			sinYaw = MathHelper.sin(yaw);
			cosYaw = MathHelper.cos(yaw);
			sinPitch = MathHelper.sin(pitch);
			cosPitch = MathHelper.cos(pitch);
			this.distance = distance;
		}

		private boolean canSee(Span span) {
			if (span.nonFinite) {
				return true;
			}
			final double dx = Math.max(0, Math.max(span.minX - x, x - span.maxX));
			final double dz = Math.max(0, Math.max(span.minZ - z, z - span.maxZ));
			final double closest = Math.sqrt(dx * dx + dz * dz);
			// Check the box corner farthest in front. A box touching the near cylinder still needs individual tests.
			return closest <= distance && (closest < 32 || forward(
					-sinYaw * cosPitch >= 0 ? span.maxX : span.minX,
					-sinPitch >= 0 ? span.maxY : span.minY,
					cosYaw * cosPitch >= 0 ? span.maxZ : span.minZ
			) > 0);
		}

		private boolean canSee(double sampleX, double sampleY, double sampleZ) {
			final double dx = sampleX - x;
			final double dz = sampleZ - z;
			final double horizontalDistance = Math.sqrt(dx * dx + dz * dz);
			return horizontalDistance <= distance && (horizontalDistance < 32 || forward(sampleX, sampleY, sampleZ) > 0);
		}

		// Keep the operation order and lookup-table trig used by Vec3d.rotateY(yaw).rotateX(pitch).
		private double forward(double sampleX, double sampleY, double sampleZ) {
			return ((sampleZ - z) * cosYaw - (sampleX - x) * sinYaw) * cosPitch - (sampleY - y) * sinPitch;
		}
	}
}
