package dev.nogadabot.core;

/** 길찾기 목표 */
public interface Goal {
	boolean done(int x, int y, int z);

	/** 목표까지 대충 남은 거리 */
	double left(int x, int y, int z);

	static double octile(int dx, int dz) {
		dx = Math.abs(dx);
		dz = Math.abs(dz);
		return Math.max(dx, dz) + 0.414 * Math.min(dx, dz);
	}

	/** 정확히 그 칸 */
	static Goal at(P p) {
		return near(p, 0);
	}

	/** 그 칸에서 r칸 이내 */
	static Goal near(P p, double r) {
		return new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				double dx = x - p.x();
				double dz = z - p.z();
				return dx * dx + dz * dz <= r * r + 0.01 && Math.abs(y - p.y()) <= Math.max(0, r);
			}

			@Override
			public double left(int x, int y, int z) {
				return Math.max(0, octile(x - p.x(), z - p.z()) + 0.6 * Math.abs(y - p.y()) - r);
			}
		};
	}

	/** 서서 손이 닿고, 사이에 막힌 게 없는 자리 */
	static Goal reach(Grid g, P target, double reach) {
		return new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				return Sight.canReach(g, x + 0.5, y + 1.62, z + 0.5, target, reach);
			}

			@Override
			public double left(int x, int y, int z) {
				return Math.max(0, octile(x - target.x(), z - target.z()) + 0.6 * Math.abs(y - target.y()) - reach);
			}
		};
	}
}
