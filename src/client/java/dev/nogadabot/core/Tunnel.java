package dev.nogadabot.core;

/**
 * 가지치기 채굴 계획. 다음에 어느 칸으로 가야 하는지만 정함.
 * 큰 굴을 따라가며 3칸마다 좌우로 가지를 뚫음 (사이에 돌 2칸을 남김).
 */
public final class Tunnel {
	public static final int[][] DIRS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
	public static final int SPACING = 3;

	private enum Phase { MAIN, SIDE, BACK }

	private final Grid g;
	private final int branch;
	private int dir;
	private Phase phase = Phase.MAIN;
	private P main;
	private int sideDir;
	private int sideLeft;
	private int sidesDone;
	private int sinceBranch;
	private int turns;

	public Tunnel(Grid g, P start, int dir, int branchLength) {
		this.g = g;
		this.main = start;
		this.dir = dir & 3;
		this.branch = branchLength;
		// 시작하자마자 양옆 가지부터
		this.sinceBranch = SPACING;
	}

	/** 큰 굴에서 멈춘 자리. BACK일 땐 여기로 돌아가야 함 */
	public P mainSpot() {
		return main;
	}

	public boolean goingBack() {
		return phase == Phase.BACK;
	}

	public boolean inBranch() {
		return phase != Phase.MAIN;
	}

	/** 앞으로 한 칸 (평지)이 안전한지 */
	public static boolean safeStep(Grid g, P cur, int d) {
		int nx = cur.x() + DIRS[d][0];
		int nz = cur.z() + DIRS[d][1];
		int y = cur.y();
		if (!g.clearable(nx, y, nz) || !g.clearable(nx, y + 1, nz)) return false;
		if (((g.at(nx, y, nz) | g.at(nx, y + 1, nz)) & Grid.WATER) != 0) return false;
		return g.floor(nx, y - 1, nz) && !lavaAhead(g, nx, y, nz, d);
	}

	private static boolean lavaAhead(Grid g, int x, int y, int z, int d) {
		int ax = x + DIRS[d][0];
		int az = z + DIRS[d][1];
		return ((g.at(ax, y, az) | g.at(ax, y + 1, az) | g.at(ax, y - 1, az)) & Grid.LAVA) != 0;
	}

	/** 가지에서 큰 굴로 돌아왔을 때. 바닥 광물을 캐서 자리가 조금 달라졌을 수 있음 */
	public void arrived(P cur) {
		main = cur;
		phase = Phase.MAIN;
	}

	/** 방금 준 칸으로 못 갔을 때. 가지였으면 돌아가고 true, 큰 굴이면 false */
	public boolean blocked() {
		if (phase == Phase.MAIN) return false;
		phase = Phase.BACK;
		return true;
	}

	/** 다음 칸. null이면 더 갈 곳이 없음. BACK 상태면 mainSpot()을 돌려줌 */
	public P next(P cur) {
		for (int guard = 0; guard < 12; guard++) {
			switch (phase) {
				case BACK -> {
					if (!cur.equals(main)) return main;
					phase = Phase.MAIN;
				}
				case SIDE -> {
					if (sideLeft > 0 && safeStep(g, cur, sideDir)) {
						sideLeft--;
						return cur.add(DIRS[sideDir][0], 0, DIRS[sideDir][1]);
					}
					phase = Phase.BACK;
				}
				case MAIN -> {
					main = cur;
					if (sinceBranch >= SPACING && sidesDone < 2) {
						sideDir = (dir + (sidesDone == 0 ? 1 : 3)) & 3;
						sidesDone++;
						sideLeft = branch;
						phase = Phase.SIDE;
						continue;
					}
					if (sidesDone >= 2) {
						sidesDone = 0;
						sinceBranch = 0;
					}
					if (safeStep(g, cur, dir)) {
						turns = 0;
						sinceBranch++;
						return cur.add(DIRS[dir][0], 0, DIRS[dir][1]);
					}
					return null;
				}
			}
		}
		return null;
	}

	public int dir() {
		return dir;
	}

	/** 앞이 막혔을 때 방향을 꺾음. 네 방향 다 막혔으면 false */
	public boolean turn(P cur) {
		for (; turns < 3; turns++) {
			dir = (dir + turns + 1) & 3; // 오른쪽, 왼쪽, 뒤 순서
			if (safeStep(g, cur, dir)) {
				turns++;
				restart(cur);
				return true;
			}
		}
		return false;
	}

	/** 다른 자리에서 이어서 (장애물을 돌아간 뒤) */
	public void restart(P cur) {
		main = cur;
		phase = Phase.MAIN;
		sidesDone = 0;
		sinceBranch = 0;
	}

	/** 계단으로 내려가는 목표: 지금 방향을 곧게 유지하면서 y까지 */
	public static Goal down(int y) {
		return new Goal() {
			@Override
			public boolean done(int px, int py, int pz) {
				return py <= y;
			}

			@Override
			public double left(int px, int py, int pz) {
				return Math.max(0, py - y) * 1.4;
			}
		};
	}

	/** 곧은 줄에서 벗어날수록 비싸게 */
	public static PathSearch.Cost straight(P from, int d) {
		int dx = DIRS[d][0];
		int dz = DIRS[d][1];
		return (x, y, z) -> {
			int rx = x - from.x();
			int rz = z - from.z();
			int side = Math.abs(rx * dz - rz * dx);
			int back = Math.max(0, -(rx * dx + rz * dz));
			return 0.4 * side + 0.8 * back;
		};
	}
}
