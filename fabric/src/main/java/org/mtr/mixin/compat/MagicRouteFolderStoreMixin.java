package org.mtr.mixin.compat;

import org.mtr.core.data.Route;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.MagicRouteRows;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Pseudo
@Mixin(targets = "org.justnoone.jme.client.DashboardRouteFolderStore", remap = false)
public abstract class MagicRouteFolderStoreMixin {

	@Inject(method = "buildRows(Lorg/mtr/core/data/Route;)Ljava/util/List;", at = @At("RETURN"), require = 0, cancellable = true)
	private static void mtr$includeRouteMarkers(Route route, CallbackInfoReturnable<List<DashboardListItem>> callback) {
		final List<DashboardListItem> original = callback.getReturnValue();
		final List<DashboardListItem> rows = MagicRouteRows.includeMarkers(route, original);
		if (rows != original) {
			callback.setReturnValue(rows);
		}
	}

	@Inject(method = "getRow(Lorg/mtr/core/data/Route;I)Lorg/justnoone/jme/client/DashboardRouteFolderStore$RowMetadata;", at = @At("RETURN"), require = 0, cancellable = true)
	private static void mtr$allowMarkerDropOnFolderMember(Route route, int index, CallbackInfoReturnable<Object> callback) {
		final Object target = MagicRouteRows.markerDropTarget(route, index);
		if (target != null) {
			callback.setReturnValue(target);
		}
	}

	@Inject(method = "handleDrag(Lorg/mtr/core/data/Route;IIZ)Z", at = @At("HEAD"), require = 0, cancellable = true)
	private static void mtr$moveRoutePoint(Route route, int from, int to, boolean after, CallbackInfoReturnable<Boolean> callback) {
		final Boolean moved = MagicRouteRows.movePoint(route, from, to, after);
		if (moved != null) {
			callback.setReturnValue(moved);
		}
	}
}
