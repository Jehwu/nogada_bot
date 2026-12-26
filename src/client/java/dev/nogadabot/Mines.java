package dev.nogadabot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import dev.nogadabot.core.P;

import net.fabricmc.loader.api.FabricLoader;

/** 전에 판 굴을 기억해 둠. 다음에 새로 계단을 안 파고 그 굴로 내려감 */
final class Mines {
	private static final int KEEP = 12;

	record Mine(String server, String dimension, List<P> trail) {
		P entrance() {
			return trail.get(0);
		}

		P face() {
			return trail.get(trail.size() - 1);
		}
	}

	private Mines() {}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("nogadabot-mines.txt");
	}

	private static List<Mine> all() {
		List<Mine> out = new ArrayList<>();
		try {
			if (!Files.exists(file())) return out;
			for (String line : Files.readAllLines(file())) {
				String[] s = line.split("\\|");
				if (s.length != 3) continue;
				List<P> trail = new ArrayList<>();
				for (String c : s[2].split(";")) {
					String[] n = c.split(",");
					trail.add(new P(Integer.parseInt(n[0]), Integer.parseInt(n[1]), Integer.parseInt(n[2])));
				}
				if (trail.size() > 1) out.add(new Mine(s[0], s[1], trail));
			}
		} catch (IOException | RuntimeException e) {
			Bot.LOG.warn("굴 기록을 못 읽음", e);
		}
		return out;
	}

	private static void write(List<Mine> mines) {
		List<String> lines = new ArrayList<>();
		for (Mine m : mines) {
			StringBuilder b = new StringBuilder(m.server.replace('|', ' ')).append('|').append(m.dimension).append('|');
			for (int i = 0; i < m.trail.size(); i++) {
				P p = m.trail.get(i);
				b.append(i == 0 ? "" : ";").append(p.x()).append(',').append(p.y()).append(',').append(p.z());
			}
			lines.add(b.toString());
		}
		try {
			Files.createDirectories(file().getParent());
			Files.write(file(), lines);
		} catch (IOException e) {
			Bot.LOG.warn("굴 기록을 못 씀", e);
		}
	}

	private static boolean here(Mine m, String dimension) {
		return m.server.equals(Config.server().replace('|', ' ')) && m.dimension.equals(dimension);
	}

	/** 입구가 같은 굴은 새 기록으로 바꿈 */
	static void save(String dimension, List<P> trail) {
		if (trail.size() < 20) return;
		List<Mine> mines = all();
		mines.removeIf(m -> here(m, dimension) && m.entrance().dist(trail.get(0)) < 4);
		mines.add(0, new Mine(Config.server().replace('|', ' '), dimension, trail));
		while (mines.size() > KEEP) mines.remove(mines.size() - 1);
		write(mines);
	}

	static void forget(String dimension, P entrance) {
		List<Mine> mines = all();
		if (mines.removeIf(m -> here(m, dimension) && m.entrance().dist(entrance) < 4)) write(mines);
	}

	/** 이 높이까지 내려가는 굴 중 입구가 가까운 것 */
	static Mine find(String dimension, P me, int y, double within) {
		Mine best = null;
		double bestD = within;
		for (Mine m : all()) {
			if (!here(m, dimension) || Math.abs(m.face().y() - y) > 24) continue;
			double d = Math.min(m.entrance().flatDist(me), nearestCell(m, me) < 4 ? 0 : 1e9);
			if (d < bestD) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}

	/** 그 자리 근처를 지나는 굴 */
	static Mine through(String dimension, P spot, double within) {
		for (Mine m : all()) if (here(m, dimension) && nearestCell(m, spot) <= within) return m;
		return null;
	}

	static double nearestCell(Mine m, P p) {
		double best = 1e9;
		for (P c : m.trail) best = Math.min(best, c.dist(p));
		return best;
	}
}
