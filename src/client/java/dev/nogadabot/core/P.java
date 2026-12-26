package dev.nogadabot.core;

/** 블록 좌표 하나 */
public record P(int x, int y, int z) {
	public P add(int dx, int dy, int dz) {
		return new P(x + dx, y + dy, z + dz);
	}

	public double dist(P o) {
		double dx = x - o.x;
		double dy = y - o.y;
		double dz = z - o.z;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	public double flatDist(P o) {
		double dx = x - o.x;
		double dz = z - o.z;
		return Math.sqrt(dx * dx + dz * dz);
	}

	@Override
	public String toString() {
		return x + ", " + y + ", " + z;
	}
}
