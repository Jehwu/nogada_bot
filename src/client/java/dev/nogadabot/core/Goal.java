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

	/** 그 점(몬스터 몸)을 때릴 수 있는 자리: 가깝고 사이가 뚫려 있음 */
	static Goal strike(Grid g, double mx, double my, double mz) {
		return new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				double ex = x + 0.5;
				double ey = y + 1.62;
				double ez = z + 0.5;
				if ((ex - mx) * (ex - mx) + (ey - my) * (ey - my) + (ez - mz) * (ez - mz) > 2.7 * 2.7) return false;
				return Sight.clear(g, ex, ey, ez, mx, my, mz);
			}

			@Override
			public double left(int x, int y, int z) {
				return Math.max(0, octile((int) Math.floor(mx) - x, (int) Math.floor(mz) - z) + 0.6 * Math.abs(my - y - 1) - 2.5);
			}
		};
	}

	/** 높이는 상관없이 그 자리 근처 */
	static Goal column(P p, double r) {
		return new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				double dx = x - p.x();
				double dz = z - p.z();
				return dx * dx + dz * dz <= r * r + 0.01;
			}

			@Override
			public double left(int x, int y, int z) {
				return Math.max(0, octile(x - p.x(), z - p.z()) - r);
			}
		};
	}

	/** 멀리 있는 블록까지 굴을 파고 갈 때. 파는 비용에 맞춰 어림값을 키워서 곧장 감 */
	static Goal tunnelTo(Grid g, P target, double reach) {
		Goal near = reach(g, target, reach);
		return new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				int side = Math.abs(x - target.x()) + Math.abs(z - target.z());
				int up = target.y() - y;
				// 몸이 있는 두 칸의 바로 옆이거나 머리 바로 위면, 파고 들어간 뒤에 반드시 보임
				if (side == 1 && (up == 0 || up == 1) || side == 0 && up == 2) return true;
				return !(side == 0 && up == -1) && near.done(x, y, z);
			}

			@Override
			public double left(int x, int y, int z) {
				double flat = octile(x - target.x(), z - target.z());
				double dy = Math.abs(y - target.y());
				// 실제 비용보다 일부러 크게 잡아야 비슷한 길을 다 뒤지지 않고 곧장 감
				return 10 * Math.max(0, Math.max(flat, dy) - 2) + 5 * Math.max(0, dy - 2) + 0.6 * flat;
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
