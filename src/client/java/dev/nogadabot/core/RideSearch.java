package dev.nogadabot.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * 말이 갈 길 찾기. 말은 넓이가 1.4칸이라 칸 가운데가 아니라 네 칸이 만나는 모서리를 따라감.
 * 점 (x, y, z)는 x-1, x와 z-1, z 네 칸을 차지함
 */
public final class RideSearch {
	/** 이만큼까지만 내려감. 말은 6칸까지 안 다침 */
	private static final int DROP = 5;
	private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

	private static final class Node {
		final P at;
		Node from;
		double cost = Double.MAX_VALUE;
		double total;
		boolean closed;

		Node(P at) {
			this.at = at;
		}
	}

	private record Entry(Node node, double total) {}

	/** 말마다 다른 것: 탄 사람 머리까지 높이, 뛰어오를 수 있는 칸 수, 물에 뜨는지 */
	public record Mount(int height, int jump, boolean swims) {}

	private final Grid g;
	private final Goal goal;
	private final Mount mount;
	private final int height;
	private final int maxNodes;
	private final PathSearch.Cost extra;
	private final Map<P, Node> nodes = new HashMap<>();
	private final Map<P, Double> spots = new HashMap<>();
	private final PriorityQueue<Entry> open = new PriorityQueue<>((a, b) -> Double.compare(a.total, b.total));
	private Node best;
	private double bestLeft = Double.MAX_VALUE;
	private boolean found;
	private boolean unloaded;
	private boolean ranOut;
	private int expanded;

	public RideSearch(Grid g, P start, Goal goal, Mount mount, int maxNodes, PathSearch.Cost extra) {
		this.g = g;
		this.goal = goal;
		this.mount = mount;
		this.height = mount.height;
		this.maxNodes = maxNodes;
		this.extra = extra;
		Node n = new Node(start);
		n.cost = 0;
		nodes.put(start, n);
		best = n;
		bestLeft = goal.left(start.x(), start.y(), start.z());
		open.add(new Entry(n, bestLeft));
	}

	/** 말이 그 점에 서 있어도 되면 추가 비용, 안 되면 -1. 용암, 낭떠러지, 낮은 천장은 안 됨 */
	public static double spot(Grid g, int x, int y, int z, Mount mount) {
		int height = mount.height;
		boolean on = false;
		double cost = 0;
		for (int cx = x - 1; cx <= x; cx++) {
			for (int cz = z - 1; cz <= z; cz++) {
				for (int h = 0; h < height; h++) {
					int f = g.at(cx, y + h, cz);
					if ((f & Grid.OPEN) == 0 || (f & (Grid.LAVA | Grid.HURT | Grid.UNLOADED | Grid.DOOR)) != 0) return -1;
					if ((f & Grid.WATER) != 0) {
						if (h > 0) return -1;
						cost += 0.5;
					}
				}
				// 물에 떠 있으면 바닥은 안 봐도 됨
				if (mount.swims && (g.at(cx, y, cz) & Grid.WATER) != 0) {
					on = true;
					continue;
				}
				boolean deep = true;
				for (int d = 1; d <= DROP; d++) {
					int f = g.at(cx, y - d, cz);
					if ((f & (Grid.LAVA | Grid.HURT)) != 0) return -1;
					if ((f & Grid.WATER) != 0) {
						if (!mount.swims) return -1;
						deep = false;
						break;
					}
					if ((f & Grid.OPEN) != 0) continue;
					if (d == 1) {
						if ((f & Grid.FARM) != 0) cost += 3;
						else if (!g.floor(cx, y - 1, cz)) return -1;
						on = true;
					}
					deep = false;
					break;
				}
				if (deep) return -1;
			}
		}
		if (!on) return -1;
		// 미끄러져도 안전하게 한 칸 바깥까지 봄
		for (int cx = x - 2; cx <= x + 1; cx++) {
			for (int cz = z - 2; cz <= z + 1; cz++) {
				if (cx >= x - 1 && cx <= x && cz >= z - 1 && cz <= z) continue;
				boolean edge = true;
				for (int d = -1; d <= DROP; d++) {
					int f = g.at(cx, y - d, cz);
					if (d <= 1 && (f & Grid.LAVA) != 0) return -1;
					if (d <= 0 && (f & Grid.HURT) != 0) cost += 3;
					if (d >= 0 && (f & Grid.OPEN) == 0) edge = false;
				}
				if (edge) cost += 1.5;
			}
		}
		return cost;
	}

	private double spot(int x, int y, int z) {
		return spots.computeIfAbsent(new P(x, y, z), p -> spot(g, p.x(), p.y(), p.z(), mount));
	}

	/** 그 점의 네 칸이 low부터 high 앞까지 비어 있는지 */
	private static boolean clear(Grid g, int x, int z, int low, int high) {
		for (int cx = x - 1; cx <= x; cx++) {
			for (int cz = z - 1; cz <= z; cz++) {
				for (int y = low; y < high; y++) {
					int f = g.at(cx, y, cz);
					if ((f & Grid.OPEN) == 0 || (f & (Grid.LAVA | Grid.HURT | Grid.UNLOADED | Grid.DOOR)) != 0) return false;
				}
			}
		}
		return true;
	}

	/** 다 찾았으면 true */
	public boolean run(int budget) {
		while (budget-- > 0) {
			Entry e = open.poll();
			if (e == null) return true;
			Node n = e.node;
			if (n.closed) continue;
			n.closed = true;
			P at = n.at;
			double left = goal.left(at.x(), at.y(), at.z());
			if (left < bestLeft) {
				bestLeft = left;
				best = n;
			}
			if (goal.done(at.x(), at.y(), at.z()) && (n.from != null || spot(at.x(), at.y(), at.z()) >= 0)) {
				best = n;
				found = true;
				return true;
			}
			if (++expanded >= maxNodes) {
				ranOut = true;
				return true;
			}
			for (int[] d : SIDES) step(n, d[0], d[1]);
		}
		return false;
	}

	private void step(Node n, int dx, int dz) {
		int x = n.at.x();
		int y = n.at.y();
		int z = n.at.z();
		int nx = x + dx;
		int nz = z + dz;
		if ((g.at(nx, y, nz) & Grid.UNLOADED) != 0 || (g.at(nx - 1, y, nz - 1) & Grid.UNLOADED) != 0) {
			unloaded = true;
			return;
		}
		boolean diagonal = dx != 0 && dz != 0;
		// 낮은 데부터: 한 칸은 그냥 올라서고, 그보다 높으면 뛰어오름
		boolean wet = (g.at(x, y, z) & Grid.WATER) != 0;
		for (int k = 0; k < 1 + DROP + Math.max(1, wet || diagonal ? 1 : mount.jump); k++) {
			int ny = k <= DROP + 1 ? y + 1 - k : y + k - DROP;
			double c = spot(nx, ny, nz);
			if (c < 0) continue;
			int low = Math.max(y, ny);
			// 올라설 때 머리가 안 걸리고, 내려갈 때 앞이 트여 있어야 함
			if (ny > y && !clear(g, x, z, y + height, ny + height)) continue;
			if (ny < y && !clear(g, nx, nz, ny + height, y + height)) continue;
			if (diagonal && (!clear(g, nx, z, low, low + height) || !clear(g, x, nz, low, low + height))) continue;
			if (extra != null) c += extra.at(nx, ny, nz);
			double cost = n.cost + (diagonal ? 1.414 : 1) + c + (ny > y + 1 ? 8 : ny > y ? 0.5 : 0.4 * (y - ny) + 3 * Math.max(0, y - ny - mount.jump));
			Node to = nodes.computeIfAbsent(new P(nx, ny, nz), Node::new);
			if (to.closed || cost >= to.cost) return;
			to.cost = cost;
			to.from = n;
			to.total = cost + 1.05 * goal.left(nx, ny, nz);
			open.add(new Entry(to, to.total));
			return;
		}
	}

	public boolean found() {
		return found;
	}

	/** 더 멀리 있는 데까지 못 본 것인지 */
	public boolean partial() {
		return unloaded || ranOut;
	}

	public List<P> path() {
		List<P> out = new ArrayList<>();
		for (Node n = best; n != null; n = n.from) out.add(n.at);
		Collections.reverse(out);
		return out;
	}
}
