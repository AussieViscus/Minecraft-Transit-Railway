package org.mtr.mod.screen;

import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Screen;
import org.mtr.mod.Init;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/** Keeps MAGIC's visible row metadata aligned with the route editor's pass-through rails. */
public final class MagicRouteRows {

	private static final Map<DashboardScreen, Layout> layouts = new WeakHashMap<>();
	private static final Store store = Store.open();

	private MagicRouteRows() {
	}

	public static List<DashboardListItem> includeMarkers(Route route, List<DashboardListItem> original) {
		final DashboardScreen dashboard = currentDashboard();
		if (dashboard == null || store == null) {
			return original;
		}
		layouts.remove(dashboard);
		final List<RouteEditorPoint> points = dashboard.getRoutePoints(route);
		if (points.isEmpty()) {
			return original;
		}
		final List<?> metadata = store.rows.get(route.getId());
		if (metadata == null || metadata.size() != original.size()) {
			return original;
		}

		final int[] stopIndices = new int[metadata.size()];
		final boolean[] child = new boolean[metadata.size()];
		try {
			for (int i = 0; i < metadata.size(); i++) {
				stopIndices[i] = store.platformIndex.getInt(metadata.get(i));
				child[i] = store.child.getBoolean(metadata.get(i));
				if (stopIndices[i] >= route.getRoutePlatforms().size()) {
					return original;
				}
			}
		} catch (IllegalAccessException | IllegalArgumentException ignored) {
			return original;
		}

		final Layout layout = new Layout(route, points, original, stopIndices, child);
		// Even a route without markers needs occurrence-aware arrows. Leave MAGIC's
		// own drag metadata and folder handling intact when no rows were inserted.
		if (layout.rows.equals(original)) return original;
		final List<Object> updatedMetadata = new ArrayList<>(layout.rows.size());
		for (final int index : layout.originalIndices) {
			updatedMetadata.add(index < 0 ? store.noPlatform : metadata.get(index));
		}
		store.rows.put(route.getId(), updatedMetadata);
		layouts.put(dashboard, layout);
		return layout.rows;
	}

	/** Null delegates a folder drag to MAGIC, whose own caller also sends committed moves to the server. */
	@Nullable
	public static Boolean movePoint(Route route, int from, int to, boolean after) {
		final DashboardScreen dashboard = currentDashboard();
		final Layout layout = layouts.get(dashboard);
		if (layout == null || layout.route != route || from < 0 || to < 0 || from >= layout.rows.size() || to >= layout.rows.size()) {
			return null;
		}
		final RouteEditorPoint moving = layout.dragPoints.get(from);
		final RouteEditorPoint target = layout.dragPoints.get(to);
		if (moving != null && moving.getStop() == null || target != null && target.getStop() == null) {
			return moving != null && target != null && dashboard.moveRoutePoint(moving, target, after);
		}
		if (moving == null || target == null || layout.isFolderMember(from) || layout.isFolderMember(to)) {
			return null;
		}
		return dashboard.moveRoutePoint(moving, target, after);
	}

	@Nullable
	public static Object markerDropTarget(Route route, int index) {
		final DashboardScreen dashboard = currentDashboard();
		final Layout layout = layouts.get(dashboard);
		if (layout == null || layout.route != route || index < 0 || index >= layout.rows.size()) {
			return null;
		}
		try {
			if (store.dragActive.getBoolean(dashboard)) {
				final int from = store.dragFrom.getInt(dashboard);
				final RouteEditorPoint moving = from < 0 || from >= layout.rows.size() ? null : layout.dragPoints.get(from);
				if (moving != null && moving.getStop() == null) {
					// MAGIC normally draws its ghost using the dragged platform's label.
					store.ghostLabel.set(dashboard, moving.getName(true));
					store.ghostColor.setInt(dashboard, 0xFF000000 | moving.getColor(true));
					if (layout.isFolderMember(index)) {
						// Only a marker drag can cross this member without changing its folder.
						return store.noPlatform;
					}
				}
			}
		} catch (IllegalAccessException ignored) {
		}
		return null;
	}

	@Nullable
	private static DashboardScreen currentDashboard() {
		final Screen screen = MinecraftClient.getInstance().getCurrentScreenMapped();
		return screen != null && screen.data instanceof DashboardScreen ? (DashboardScreen) screen.data : null;
	}

	static final class Layout {
		final Route route;
		final List<DashboardListItem> rows = new ArrayList<>();
		final List<Integer> originalIndices = new ArrayList<>();
		final List<RouteEditorPoint> dragPoints = new ArrayList<>();
		private final boolean[] children;

		Layout(Route route, List<RouteEditorPoint> points, List<DashboardListItem> original, int[] stopIndices, boolean[] child) {
			this.route = route;
			children = child;
			final Map<RoutePlatformData, Integer> pointIndices = new IdentityHashMap<>();
			for (int i = 0; i < points.size(); i++) {
				if (points.get(i).getStop() != null) {
					pointIndices.put(points.get(i).getStop(), i);
				}
			}

			// MAGIC groups folder members ahead of the ungrouped stops. A collapsed
			// folder omits its members and their incoming rails from the visible list.
			final Map<RoutePlatformData, Integer> ungrouped = new IdentityHashMap<>();
			for (int i = 0; i < original.size(); i++) {
				if (stopIndices[i] < 0) {
					add(original.get(i), i, null);
				} else {
					final RoutePlatformData stop = route.getRoutePlatforms().get(stopIndices[i]);
					final Integer pointIndex = pointIndices.get(stop);
					if (pointIndex != null) {
						if (child[i]) {
							addMarkersBefore(points, pointIndex);
							add(original.get(i), i, points.get(pointIndex));
						} else {
							ungrouped.put(stop, i);
						}
					}
				}
			}

			final Set<RoutePlatformData> published = Collections.newSetFromMap(new IdentityHashMap<>());
			published.addAll(route.getRoutePlatforms());
			for (int i = 0; i < points.size(); i++) {
				final RouteEditorPoint point = points.get(i);
				final RoutePlatformData stop = point.getStop();
				if (stop != null) {
					final Integer index = ungrouped.get(stop);
					if (index != null) {
						addMarkersBefore(points, i);
						add(original.get(index), index, point);
					} else if (stop.platform == null || !published.contains(stop)) {
						// MAGIC has no row for missing platforms or unfinished map selections.
						addMarkersBefore(points, i);
						add(point, -1, point);
					}
				}
			}
			addMarkersBefore(points, points.size());
		}

		private void addMarkersBefore(List<RouteEditorPoint> points, int end) {
			int start = end;
			while (start > 0 && points.get(start - 1).getStop() == null) {
				start--;
			}
			for (int i = start; i < end; i++) {
				add(points.get(i), -1, points.get(i));
			}
		}

		private void add(DashboardListItem row, int originalIndex, @Nullable RouteEditorPoint dragPoint) {
			row.routePoint = dragPoint;
			rows.add(row);
			originalIndices.add(originalIndex);
			dragPoints.add(dragPoint);
		}

		private boolean isFolderMember(int visibleIndex) {
			final int index = originalIndices.get(visibleIndex);
			return index >= 0 && children[index];
		}
	}

	// MAGIC is optional and has no public method to insert an entry into its row
	// metadata. Probe its contracts once so other addon versions can keep their UI.
	private static final class Store {
		final Map<Long, List<?>> rows;
		final Field platformIndex;
		final Field child;
		final Object noPlatform;
		final Field dragActive;
		final Field dragFrom;
		final Field ghostLabel;
		final Field ghostColor;

		@SuppressWarnings("unchecked")
		private Store() throws ReflectiveOperationException {
			final Class<?> folderStore = Class.forName("org.justnoone.jme.client.DashboardRouteFolderStore");
			final Class<?> row = Class.forName(folderStore.getName() + "$RowMetadata");
			folderStore.getDeclaredMethod("handleDrag", Route.class, int.class, int.class, boolean.class);
			final Field visibleRows = folderStore.getDeclaredField("visibleRowsByRoute");
			visibleRows.setAccessible(true);
			rows = (Map<Long, List<?>>) visibleRows.get(null);
			platformIndex = row.getField("platformIndex");
			child = row.getField("child");
			final Method platform = row.getDeclaredMethod("platform", int.class, long.class);
			platform.setAccessible(true);
			// An ordinary draggable row with no platform lets edit and delete reach MTR.
			noPlatform = platform.invoke(null, -1, 0L);
			dragActive = dashboardField("jme$dragActive");
			dragFrom = dashboardField("jme$dragFromIndex");
			ghostLabel = dashboardField("jme$dragGhostLabel");
			ghostColor = dashboardField("jme$dragGhostColor");
		}

		private static Field dashboardField(String name) throws NoSuchFieldException {
			final Field field = DashboardScreen.class.getDeclaredField(name);
			field.setAccessible(true);
			return field;
		}

		@Nullable
		static Store open() {
			try {
				return new Store();
			} catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
				Init.LOGGER.info("MAGIC route folder integration is unavailable", exception);
				return null;
			}
		}
	}
}
