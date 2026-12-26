package dev.nogadabot.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** 시야와 노출 판정 */
public final class Sight {
	private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

	private Sight() {}

	/** 눈 위치에서 target의 어느 면이든 보이고 손이 닿는지 */
	public static boolean canReach(Grid g, double ex, double ey, double ez, P target, double reach) {
		double cx = target.x() + 0.5;
		double cy = target.y() + 0.5;
		double cz = target.z() + 0.5;
		double d2 = (ex - cx) * (ex - cx) + (ey - cy) * (ey - cy) + (ez - cz) * (ez - cz);
		if (d2 > (reach + 0.9) * (reach + 0.9)) return false;
		for (int[] f : FACES) {
			double px = cx + f[0] * 0.5;
			double py = cy + f[1] * 0.5;
			double pz = cz + f[2] * 0.5;
			// 등지고 있는 면은 안 보임
			if ((ex - px) * f[0] + (ey - py) * f[1] + (ez - pz) * f[2] <= 0.05) continue;
			double dx = px - ex;
			double dy = py - ey;
			double dz = pz - ez;
			if (dx * dx + dy * dy + dz * dz > reach * reach) continue;
			if (clear(g, ex, ey, ez, px + f[0] * 0.01, py + f[1] * 0.01, pz + f[2] * 0.01)) return true;
		}
		return false;
	}

	/** 두 점 사이의 칸이 전부 뚫려 있는지 */
	public static boolean clear(Grid g, double ax, double ay, double az, double bx, double by, double bz) {
		int x = (int) Math.floor(ax);
		int y = (int) Math.floor(ay);
		int z = (int) Math.floor(az);
		int tx = (int) Math.floor(bx);
		int ty = (int) Math.floor(by);
		int tz = (int) Math.floor(bz);
		double dx = bx - ax;
		double dy = by - ay;
		double dz = bz - az;
		int sx = dx > 0 ? 1 : -1;
		int sy = dy > 0 ? 1 : -1;
		int sz = dz > 0 ? 1 : -1;
		double ix = dx == 0 ? Double.MAX_VALUE : Math.abs(1 / dx);
		double iy = dy == 0 ? Double.MAX_VALUE : Math.abs(1 / dy);
		double iz = dz == 0 ? Double.MAX_VALUE : Math.abs(1 / dz);
		double nx = dx == 0 ? Double.MAX_VALUE : (dx > 0 ? x + 1 - ax : ax - x) * ix;
		double ny = dy == 0 ? Double.MAX_VALUE : (dy > 0 ? y + 1 - ay : ay - y) * iy;
		double nz = dz == 0 ? Double.MAX_VALUE : (dz > 0 ? z + 1 - az : az - z) * iz;
		for (int i = 0; i < 128; i++) {
			if ((g.at(x, y, z) & Grid.OPEN) == 0) return false;
			if (x == tx && y == ty && z == tz) return true;
			if (nx <= ny && nx <= nz) {
				x += sx;
				nx += ix;
			} else if (ny <= nz) {
				y += sy;
				ny += iy;
			} else {
				z += sz;
				nz += iz;
			}
		}
		return false;
	}

	/**
	 * 내가 있는 빈 공간과 이어진 곳에 겉으로 드러난 블록만 찾음 (벽 속은 안 봄).
	 * 가까운 순서.
	 */
	public static List<P> exposed(Grid g, P head, int radius, Predicate<P> wanted) {
		Map<P, Integer> seen = new HashMap<>();
		List<P> out = new ArrayList<>();
		ArrayDeque<P> queue = new ArrayDeque<>();
		if ((g.at(head) & Grid.OPEN) == 0) return out;
		queue.add(head);
		seen.put(head, 0);
		while (!queue.isEmpty()) {
			P c = queue.poll();
			int d = seen.get(c);
			for (int[] f : FACES) {
				P n = c.add(f[0], f[1], f[2]);
				if (seen.containsKey(n)) continue;
				seen.put(n, d + 1);
				if ((g.at(n) & Grid.OPEN) != 0) {
					if (d + 1 <= radius) queue.add(n);
				} else if (wanted.test(n)) {
					out.add(n);
				}
			}
		}
		return out;
	}
}
