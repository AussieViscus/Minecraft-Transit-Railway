package org.mtr.mod.screen;

import org.mtr.core.data.NameColorDataBase;

import javax.annotation.Nullable;
import java.util.Locale;

public class DashboardListItem implements Comparable<DashboardListItem> {

	public final long id;
	public final NameColorDataBase data;
	private final String name;
	private final int color;
	// Route rows can be grouped by a dashboard addon, so their visible index is not the stop index.
	@Nullable RouteEditorPoint routePoint;

	public DashboardListItem(long id, String name, int color) {
		this.id = id;
		this.name = name;
		this.color = color;
		data = null;
	}

	public DashboardListItem(NameColorDataBase data) {
		this.id = data.getId();
		this.name = data.getName();
		this.color = data.getColor();
		this.data = data;
	}

	public String getName(boolean formatted) {
		return name;
	}

	boolean matchesSearch(String lowerCaseQuery) {
		return getName(true).toLowerCase(Locale.ENGLISH).contains(lowerCaseQuery);
	}

	public int getColor(boolean formatted) {
		return color;
	}

	public boolean canEdit() {
		return true;
	}

	public boolean canDrawArea() {
		return true;
	}

	private String combineNameColorId() {
		return (name + color + id).toLowerCase(Locale.ENGLISH);
	}

	@Override
	public int compareTo(DashboardListItem compare) {
		return combineNameColorId().compareTo(compare.combineNameColorId());
	}
}
