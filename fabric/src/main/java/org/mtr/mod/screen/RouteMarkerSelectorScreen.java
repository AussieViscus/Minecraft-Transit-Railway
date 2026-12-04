package org.mtr.mod.screen;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.generated.lang.TranslationProvider;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Edits the incoming rails for one leg, independently of how the dashboard groups stops. */
final class RouteMarkerSelectorScreen extends DashboardListSelectorScreen {

	private final int availableCount;

	private RouteMarkerSelectorScreen(ScreenExtension parent, ObjectArrayList<DashboardListItem> rows, LongArrayList selection, int availableCount, Runnable onClose) {
		super(onClose, new ObjectImmutableList<>(rows), selection, false, true, parent);
		this.availableCount = availableCount;
	}

	static RouteMarkerSelectorScreen create(ScreenExtension parent, ObjectArrayList<String> markerIds, Consumer<ObjectArrayList<String>> onChange) {
		final ObjectArrayList<DashboardListItem> rows = new ObjectArrayList<>();
		final ObjectArrayList<String> railIds = new ObjectArrayList<>();
		final Map<String, Integer> rowByRail = new HashMap<>();
		for (final Rail rail : MinecraftClientData.getDashboardInstance().rails) {
			if (rail.isRouteMarker()) {
				final Position first = rail.getPosition1();
				final Position second = rail.getPosition2();
				final String label = TranslationProvider.GUI_MTR_ROUTE_MARKER_RAIL.getString(first.getX(), first.getY(), first.getZ(), second.getX(), second.getY(), second.getZ());
				rowByRail.put(rail.getHexId(), rows.size());
				rows.add(new DashboardListItem(rows.size(), label, RouteEditorPoint.MARKER_COLOR));
				railIds.add(rail.getHexId());
			}
		}
		final int availableCount = rows.size();
		final LongArrayList selection = new LongArrayList();
		for (final String markerId : markerIds) {
			// Missing markers can still be moved or removed from the selected list.
			final int index = rowByRail.computeIfAbsent(markerId, missingId -> {
				railIds.add(missingId);
				final int missingIndex = rows.size();
				rows.add(new DashboardListItem(missingIndex, TranslationProvider.GUI_MTR_MISSING_ROUTE_MARKER.getString(), RouteEditorPoint.MARKER_COLOR));
				return missingIndex;
			});
			selection.add(index);
		}
		return new RouteMarkerSelectorScreen(parent, rows, selection, availableCount, () -> {
			final ObjectArrayList<String> result = new ObjectArrayList<>();
			for (final long index : selection) {
				result.add(railIds.get((int) index));
			}
			if (!result.equals(markerIds)) {
				onChange.accept(result);
			}
		});
	}

	@Override
	protected boolean isAvailable(DashboardListItem item) {
		return item.id < availableCount;
	}
}
