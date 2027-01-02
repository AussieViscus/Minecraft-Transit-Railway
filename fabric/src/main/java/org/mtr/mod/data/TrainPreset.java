package org.mtr.mod.data;

/** Editable starting points, not automatic overrides. Sources and assumptions
 * are in tools/victrains/DRIVING.md. Rows use km/h and m/s². */
public enum TrainPreset {
	HCMT("HCMT", 1.10, 1.10, 35, 1.10, 1.10, 85, 0.52, 1.05, 130, 0.24, 0.97),
	XTRAPOLIS("X'Trapolis 100", 1.20, 1.00, 35, 1.08, 1.00, 75, 0.52, 0.97, 115, 0.25, 0.91),
	XTRAPOLIS_200("X'Trapolis 2.0", 1.20, 1.15, 35, 1.13, 1.15, 80, 0.54, 1.10, 130, 0.26, 1.02),
	SIEMENS("Siemens", 1.00, 0.90, 40, 0.94, 0.90, 80, 0.49, 0.87, 115, 0.24, 0.83),
	COMENG("Comeng", 0.80, 0.85, 35, 0.73, 0.85, 75, 0.37, 0.82, 115, 0.16, 0.77),
	// Fit the VRIOGS 009.3 Rev B elapsed times on level track.
	VLOCITY("VLocity", 0.84, 0.95, 18, 0.76, 0.95, 130, 0.19, 0.93, 160, 0.09, 0.90);

	public final String label;
	public final double acceleration, braking;
	private final double[] points;

	TrainPreset(String label, double acceleration, double braking, double... points) {
		this.label = label;
		this.acceleration = acceleration;
		this.braking = braking;
		this.points = points;
	}

	public double[] curve() {
		return points.clone();
	}
}
