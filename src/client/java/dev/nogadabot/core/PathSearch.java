package dev.nogadabot.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** A* 길찾기. 한 틱에 조금씩 나눠서 돌릴 수 있음 */
public final class PathSearch {
	/** 칸마다 더해지는 비용 (몬스터 근처 피하기 등) */
	public interface Cost {
		double at(int x, int y, int z);
	}

	/** 블록 하나 놓는 비용. 이만큼은 돌아가더라도 걸어가는 쪽을 고름 */
	private static final double PLACE = 9;
	private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
	private static final int[][] DIAGONALS = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

	private static final class Node implements Comparable<Node> {
		final int x, y, z;
		Node from;
		/** 여기까지 오면서 놓은 블록 수 */
		int used;
		double cost = Double.MAX_VALUE;
		double total;
		boolean closed;

		Node(int x, int y, int z) {
			this.x = x;
			this.y = y;
			this.z = z;
		}

		@Override
		public int compareTo(Node o) {
			return Double.compare(total, o.total);
		}
	}

	private record Entry(Node node, double total) implements Comparable<Entry> {
		@Override
		public int compareTo(Entry o) {
			return Double.compare(total, o.total);
		}
	}

	private final Grid g;
	private final Goal goal;
	private final boolean dig;
	private final int maxDrop;
	private final int maxNodes;
	private final Cost extra;
	/** 놓을 수 있는 블록 수. 0이면 걷기만 함 */
	private final int blocks;
	/** 블록 하나 놓는 비용 */
	public double place = PLACE;
	private final Map<Long, Node> nodes = new HashMap<>();
	private final PriorityQueue<Entry> open = new PriorityQueue<>();
	private int expanded;
	private Node best;
	private double bestLeft = Double.MAX_VALUE;
	private Node end;
	private boolean finished;
	/** 아직 안 불러온 지역에 닿았는지 (멀리 가는 중) */
	private boolean touchedUnloaded;

	public PathSearch(Grid g, P start, Goal goal, boolean dig, int maxDrop, int maxNodes, Cost extra) {
		this(g, start, goal, dig, maxDrop, maxNodes, extra, 0);
	}

	public PathSearch(Grid g, P start, Goal goal, boolean dig, int maxDrop, int maxNodes, Cost extra, int blocks) {
		this.g = g;
		this.goal = goal;
		this.dig = dig;
		this.maxDrop = maxDrop;
		this.maxNodes = maxNodes;
		this.extra = extra;
		this.blocks = blocks;
		Node s = node(start.x(), start.y(), start.z());
		s.cost = 0;
		s.total = goal.left(s.x, s.y, s.z);
		open.add(new Entry(s, s.total));
	}

	private static long key(int x, int y, int z) {
		return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
	}

	private Node node(int x, int y, int z) {
		return nodes.computeIfAbsent(key(x, y, z), k -> new Node(x, y, z));
	}

	/** budget개만큼 탐색. 끝났으면 true */
	public boolean run(int budget) {
		while (!finished && budget-- > 0) {
			Entry e = open.poll();
			if (e == null || expanded >= maxNodes) {
				finished = true;
				break;
			}
			Node n = e.node();
			if (n.closed) {
				budget++;
				continue;
			}
			n.closed = true;
			expanded++;
			if (goal.done(n.x, n.y, n.z)) {
				end = n;
				finished = true;
				break;
			}
			double left = goal.left(n.x, n.y, n.z);
			if (left < bestLeft) {
				bestLeft = left;
				best = n;
			}
			expand(n);
		}
		return finished;
	}

	/** 목표에 닿았는지 */
	public boolean found() {
		return end != null;
	}

	public boolean touchedUnloaded() {
		return touchedUnloaded;
	}

	public boolean ranOut() {
		return expanded >= maxNodes;
	}

	/** 찾은 길 (못 찾았으면 가장 가까이 간 곳까지). 첫 칸은 출발점 */
	public List<P> path() {
		Node n = end != null ? end : best;
		List<P> out = new ArrayList<>();
		for (; n != null; n = n.from) out.add(new P(n.x, n.y, n.z));
		Collections.reverse(out);
		return out;
	}

	private double clearCost(int x, int y, int z) {
		int f = g.at(x, y, z);
		if ((f & Grid.UNLOADED) != 0) {
			touchedUnloaded = true;
			return -1;
		}
		if (g.open(x, y, z)) return dig && g.lavaNear(x, y, z) ? -1 : (f & Grid.DOOR) != 0 ? 2 : 0;
		return dig && g.safeDig(x, y, z) ? 3 : -1;
	}

	/** 이번에 캘 칸이 방금 지나온 길의 바닥이거나, 새로 설 바닥을 오는 길에 이미 캤으면 안 됨 */
	private boolean undermines(Node from, int x, int y, int z) {
		boolean floorKept = (g.at(x, y - 1, z) & Grid.OPEN) != 0;
		int top = Math.max(from.y, y) + 2;
		Node a = from;
		for (int i = 0; a != null && i < 24; i++, a = a.from) {
			if (a.x == x && a.z == z) {
				// 조상의 바닥이 이번에 비울 칸 안에 있음
				if (a.y - 1 >= y && a.y - 1 <= top) return true;
				// 새 바닥이 조상이 비운 칸 안에 있음
				if (!floorKept && y - 1 >= a.y && y - 1 <= a.y + 2) return true;
			}
			if (y > from.y && a.x == from.x && a.z == from.z && a != from && a.y - 1 == from.y + 2) return true;
		}
		return false;
	}

	private void link(Node from, int x, int y, int z, double cost) {
		link(from, x, y, z, cost, 0);
	}

	private void link(Node from, int x, int y, int z, double cost, int place) {
		if (from.used + place > blocks) return;
		if (dig && undermines(from, x, y, z)) return;
		if (from.y != y && (g.at(x, y - 1, z) & Grid.FARM) != 0) return;
		int feet = g.at(x, y, z);
		if ((feet & Grid.WATER) != 0) cost += (g.at(x, y + 1, z) & Grid.WATER) != 0 ? 8 : 2;
		if (hurtBeside(x, y, z)) cost += 6;
		if (extra != null) cost += extra.at(x, y, z);
		Node to = node(x, y, z);
		if (to.closed || from.cost + cost >= to.cost) return;
		to.cost = from.cost + cost;
		to.total = to.cost + goal.left(x, y, z);
		to.from = from;
		to.used = from.used + place;
		open.add(new Entry(to, to.total));
	}

	private boolean hurtBeside(int x, int y, int z) {
		for (int[] d : SIDES) {
			if ((g.at(x + d[0], y, z + d[1]) & (Grid.LAVA | Grid.HURT)) != 0) return true;
			if ((g.at(x + d[0], y - 1, z + d[1]) & Grid.LAVA) != 0) return true;
		}
		return false;
	}

	private boolean support(int x, int y, int z) {
		return g.floor(x, y - 1, z) || (g.at(x, y, z) & Grid.WATER) != 0;
	}

	private void expand(Node n) {
		int x = n.x;
		int y = n.y;
		int z = n.z;
		boolean inWater = (g.at(x, y, z) & Grid.WATER) != 0;
		boolean low = !inWater && (g.at(x, y - 1, z) & Grid.LOW) != 0;
		for (int[] d : SIDES) {
			int nx = x + d[0];
			int nz = z + d[1];
			double feet = clearCost(nx, y, nz);
			double head = clearCost(nx, y + 1, nz);
			// 평지
			if (feet >= 0 && head >= 0 && support(nx, y, nz)) {
				link(n, nx, y, nz, 1 + feet + head);
			}
			// 한 칸 위로 점프
			if (head >= 0) {
				double top = clearCost(nx, y + 2, nz);
				double above = clearCost(x, y + 2, z);
				if (top >= 0 && above >= 0 && g.floor(nx, y, nz) && !(low && (g.at(nx, y, nz) & Grid.LOW) == 0)) {
					link(n, nx, y + 1, nz, 1.8 + head + top + above);
				}
			}
			// 아래로
			if (feet >= 0 && head >= 0 && !support(nx, y, nz) || dig && feet >= 0 && head >= 0) {
				double cost = 1 + feet + head;
				for (int k = 1; k <= Math.max(maxDrop, 1); k++) {
					double c = clearCost(nx, y - k, nz);
					// 캐면서 내려갈 땐 한 칸씩만 (계단)
					if (c < 0 || c > 0 && k > 1) break;
					cost += c + 0.4;
					if (support(nx, y - k, nz)) {
						link(n, nx, y - k, nz, cost);
						break;
					}
				}
			}
		}
		for (int[] d : DIAGONALS) {
			int nx = x + d[0];
			int nz = z + d[1];
			if (g.stand(nx, y, nz) && g.open(nx, y, z) && g.open(nx, y + 1, z) && g.open(x, y, nz) && g.open(x, y + 1, nz)
					&& ((g.at(nx, y, z) | g.at(x, y, nz)) & Grid.DOOR) == 0) {
				link(n, nx, y, nz, 1.414);
			}
		}
		// 물속에서 위로
		if (inWater && g.open(x, y + 1, z) && g.open(x, y + 2, z) && (g.at(x, y + 1, z) & Grid.WATER) != 0) {
			link(n, x, y + 1, z, 1);
		}
		if (blocks > n.used) build(n, inWater);
	}

	/** 블록을 놓아서 가는 길: 다리, 쌓고 올라가기, 물가에 발판 */
	private void build(Node n, boolean inWater) {
		int x = n.x;
		int y = n.y;
		int z = n.z;
		if (inWater) {
			if ((g.at(x, y + 1, z) & Grid.WATER) != 0 || !g.open(x, y + 2, z)) return;
			for (int[] d : SIDES) {
				int nx = x + d[0];
				int nz = z + d[1];
				if ((g.at(nx, y, nz) & Grid.REPLACE) == 0 || (g.at(nx, y, nz) & Grid.LAVA) != 0) continue;
				if (g.open(nx, y + 1, nz) && g.open(nx, y + 2, nz) && attachable(g, nx, y, nz)) link(n, nx, y + 1, nz, 2 + place, 1);
			}
			return;
		}
		// 작업대나 상자 위에서는 놓으려다 열어 버림
		if ((g.at(x, y - 1, z) & Grid.USE) != 0) return;
		for (int[] d : SIDES) {
			int nx = x + d[0];
			int nz = z + d[1];
			int under = g.at(nx, y - 1, nz);
			if (!g.open(nx, y, nz) || !g.open(nx, y + 1, nz) || support(nx, y, nz) || (under & Grid.REPLACE) == 0) continue;
			link(n, nx, y, nz, 1 + place + ((under & Grid.LAVA) != 0 ? 10 : 0), 1);
			// 절벽 벽에 발판을 붙이고 한 칸 내려가기
			int step = g.at(nx, y - 2, nz);
			if (g.open(nx, y - 1, nz) && !support(nx, y - 1, nz) && (step & Grid.REPLACE) != 0 && (step & (Grid.LAVA | Grid.WATER)) == 0 && attachable(g, nx, y - 2, nz)) {
				link(n, nx, y - 1, nz, 1.4 + place, 1);
			}
		}
		// 발밑이 꽉 찬 블록이거나 방금 놓은 블록일 때만 쌓을 수 있음
		int floor = g.at(x, y - 1, z);
		if ((g.at(x, y, z) & Grid.REPLACE) != 0 && ((floor & Grid.FULL) != 0 || (floor & Grid.REPLACE) != 0) && g.open(x, y + 1, z) && g.open(x, y + 2, z)) {
			link(n, x, y + 1, z, 1 + place, 1);
		}
	}

	/** 그 칸에 블록을 붙일 만한 자연 블록이 옆이나 아래에 있는지 */
	public static boolean attachable(Grid g, int x, int y, int z) {
		return holds(g.at(x, y - 1, z)) || holds(g.at(x + 1, y, z)) || holds(g.at(x - 1, y, z)) || holds(g.at(x, y, z + 1)) || holds(g.at(x, y, z - 1));
	}

	/** 우클릭해도 아무 일 없는 꽉 찬 블록 */
	public static boolean holds(int flags) {
		return (flags & Grid.FULL) != 0 && (flags & (Grid.OPEN | Grid.BUILT)) == 0;
	}

	/** from에서 to로 갈 때 비어 있어야 하는 칸들 (캐는 순서대로) */
	public static List<P> needed(P from, P to) {
		List<P> out = new ArrayList<>(4);
		if (to.y() > from.y()) out.add(from.add(0, 2, 0));
		if (to.y() < from.y()) {
			for (int y = from.y() + 1; y > to.y() + 1; y--) out.add(new P(to.x(), y, to.z()));
		}
		out.add(to.add(0, 1, 0));
		out.add(to);
		if (from.x() != to.x() && from.z() != to.z()) {
			out.add(new P(from.x(), to.y() + 1, to.z()));
			out.add(new P(from.x(), to.y(), to.z()));
			out.add(new P(to.x(), to.y() + 1, from.z()));
			out.add(new P(to.x(), to.y(), from.z()));
		}
		return out;
	}
}
