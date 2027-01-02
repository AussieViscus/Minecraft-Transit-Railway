package org.mtr.mod.screen;

import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Route;
import org.mtr.core.data.RoutePlatformData;
import org.mtr.mod.generated.lang.TranslationProvider;

import javax.annotation.Nullable;

/** One row in the dashboard's ordered list of stops and pass-through rails. */
public final class RouteEditorPoint extends DashboardListItem {

	static final int MARKER_COLOR = 0xFFBE3D;
	@Nullable final RoutePlatformData stop;
	@Nullable final String markerId;
	@Nullable final Position position;

	RouteEditorPoint(RoutePlatformData stop) {
		super(0, "", stop.platform == null || stop.platform.area == null ? 0 : stop.platform.area.getColor());
		this.stop = stop;
		routePoint = this;
		markerId = null;
		position = stop.platform == null ? null : stop.platform.getMidPosition();
	}

	RouteEditorPoint(String markerId, @Nullable Rail rail) {
		super(0, rail == null ? TranslationProvider.GUI_MTR_MISSING_ROUTE_MARKER.getString() : markerName(rail), MARKER_COLOR);
		stop = null;
		routePoint = this;
		this.markerId = markerId;
		position = rail == null ? null : markerPosition(rail);
	}

	/** The passenger stop for this occurrence, or null for a pass-through rail. */
	@Nullable
	public RoutePlatformData getStop() {
		return stop;
	}

	@Override
	public boolean canDrawArea() {
		return stop != null;
	}

	@Override
	public String getName(boolean formatted) {
		if (stop == null) {
			return super.getName(formatted);
		}
		final Platform platform = stop.platform;
		if (platform == null) {
			return TranslationProvider.GUI_MTR_MISSING_ROUTE_PLATFORM.getString();
		}
		final String customDestination = stop.getCustomDestination();
		final String prefix = customDestination.isEmpty() ? "" : Route.destinationIsReset(customDestination) ? "\"" : "*";
		return prefix + (platform.area == null ? "" : platform.area.getName() + " ") + "(" + platform.getName() + ")";
	}

	static Position markerPosition(Rail rail) {
		return new Position(rail.railMath.getPosition(rail.railMath.getLength() / 2, false));
	}

	static String markerName(Rail rail) {
		final Position pos = markerPosition(rail);
		return TranslationProvider.GUI_MTR_ROUTE_MARKER_AT.getString(pos.getX(), pos.getY(), pos.getZ());
	}
}
