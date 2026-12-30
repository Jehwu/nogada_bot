package dev.nogadabot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 재료를 어떻게 구할지 계산: 있는 것 → 조합 → 굽기 → 캐기 */
final class Supply {
	enum Kind { GET, CRAFT, SMELT, FILL }

	/** GET은 job이 할 일, CRAFT와 SMELT는 recipe를 times번 */
	record Step(Kind kind, Job job, Recipes.Recipe recipe, int times, String what) {}

	/** 가진 것 (인벤 + 상자) */
	private Map<String, Integer> have;
	private List<Step> steps = new ArrayList<>();
	/** 구할 방법이 없는 것 */
	final Map<String, Integer> missing = new LinkedHashMap<>();
	private final boolean nether;
	private boolean table;
	private boolean furnace;

	/** nether: 지금 네더인지. table, furnace: 근처에 이미 있는지 */
	Supply(Map<String, Integer> have, boolean nether, boolean table, boolean furnace) {
		this.have = new HashMap<>(have);
		this.nether = nether;
		this.table = table;
		this.furnace = furnace;
	}

	/** 필요한 걸 다 갖추기까지 할 일. 못 구하는 건 missing에 */
	List<Step> solve(Map<String, Integer> needs) {
		// 양동이처럼 다른 재료와 겹치는 것보다 완성품부터 잡아 둠
		for (var e : needs.entrySet()) if (!Recipes.options(e.getKey()).isEmpty()) hold(e.getKey(), e.getValue());
		for (var e : needs.entrySet()) {
			int lack = e.getValue() - held.getOrDefault(e.getKey(), 0);
			if (lack > 0) make(e.getKey(), lack, new HashSet<>(), true);
		}
		return steps;
	}

	private int looked;
	private final Map<String, Integer> held = new HashMap<>();

	private void hold(String key, int n) {
		held.merge(key, take(key, n), Integer::sum);
	}

	/** 가진 것 중에 쓰기로 한 개수 */
	Map<String, Integer> used(Map<String, Integer> before) {
		Map<String, Integer> out = new HashMap<>();
		for (var e : before.entrySet()) {
			int u = e.getValue() - have.getOrDefault(e.getKey(), 0);
			if (u > 0) out.put(e.getKey(), u);
		}
		return out;
	}

	/** 가진 것에서 최대 n개 씀. 쓴 개수 */
	private int take(String key, int n) {
		int got = 0;
		for (String o : Recipes.options(key)) {
			int h = Math.min(have.getOrDefault(o, 0), n - got);
			if (h <= 0) continue;
			have.merge(o, -h, Integer::sum);
			got += h;
		}
		return got;
	}

	private record Save(Map<String, Integer> have, List<Step> steps, boolean table, boolean furnace) {}

	private Save save() {
		return new Save(new HashMap<>(have), new ArrayList<>(steps), table, furnace);
	}

	private void back(Save s) {
		have = new HashMap<>(s.have());
		steps = new ArrayList<>(s.steps());
		table = s.table();
		furnace = s.furnace();
	}

	private boolean make(String key, int n, Set<String> path, boolean gather) {
		n -= take(key, n);
		if (n <= 0) return true;
		if (++looked > 40000 || !path.add(key)) return false;
		try {
			List<String> options = Recipes.options(key);
			if (key.equals("water_bucket")) {
				if (make("bucket", n, path, gather)) {
					steps.add(new Step(Kind.FILL, null, null, n, key));
					return true;
				}
				if (gather && path.size() == 1) missing.merge(key, n, Integer::sum);
				return false;
			}
			if (options.size() > 1) options = byWood(options);
			// 가진 재료만으로 되는 게 있으면 그걸로. 아무 나무나 되는 건 종류를 섞어서라도
			for (String o : options) {
				if (!o.equals(key) && path.contains(o)) continue;
				for (Recipes.Recipe r : Recipes.of(o)) {
					for (int k = n; k > 0; ) {
						Save s = save();
						if (cook(r, k, path, false)) {
							n -= k;
							if (n <= 0) return true;
							k = Math.min(k, n);
						} else {
							back(s);
							k = options.size() > 1 && options.size() < 40 ? k / 2 : 0;
						}
					}
				}
			}
			if (dig(key, options, n, gather)) return true;
			if (gather) {
				// 여러 방법 중에 품이 제일 덜 드는 것
				Save before = save();
				Save best = null;
				double least = Double.MAX_VALUE;
				int looks = 0;
				for (String o : options) {
					if (!o.equals(key) && path.contains(o)) continue;
					for (Recipes.Recipe r : Recipes.of(o)) {
						if (cook(r, n, path, true) && work() < least) {
							least = work();
							best = save();
						}
						back(before);
					}
					// 나무 종류가 많아도 앞의 몇 개만 봐도 구할 수 있는지 앎
					if (++looks >= 2 && best != null) break;
					if (looks >= 6) break;
				}
				if (best != null) {
					back(best);
					return true;
				}
			}
			if (gather && path.size() == 1) missing.merge(key, n, Integer::sum);
			return false;
		} finally {
			path.remove(key);
		}
	}

	/** 가진 나무 종류부터 */
	private List<String> byWood(List<String> options) {
		Map<String, Integer> score = new HashMap<>();
		for (String o : options) {
			String wood = o.replaceAll("_[a-z]+$", "");
			int n = 0;
			for (var e : have.entrySet()) if (e.getKey().startsWith(wood + "_") && (e.getKey().endsWith("_log") || e.getKey().endsWith("_planks"))) n += e.getValue();
			score.put(o, n);
		}
		List<String> out = new ArrayList<>(options);
		out.sort((a, b) -> score.get(b) - score.get(a));
		return out;
	}

	/** 캐서 바로 나오는 것 */
	private boolean dig(String key, List<String> options, int n, boolean gather) {
		if (!gather) return false;
		for (String o : options) {
			Job j = job(o, n, nether);
			if (j != null) {
				// 같은 걸 두 번 캐러 가지 않게 합침
				for (int i = 0; i < steps.size(); i++) {
					Step s = steps.get(i);
					if (s.kind() == Kind.GET && s.job().kind() == j.kind() && s.job().ore() == j.ore()) {
						steps.set(i, new Step(Kind.GET, j.withCount(s.job().count() + n), null, 0, s.what()));
						return true;
					}
				}
				steps.add(new Step(Kind.GET, j, null, 0, o));
				return true;
			}
		}
		return false;
	}

	/** 지금까지 할 일의 양 */
	private double work() {
		double w = 0;
		for (Step s : steps) w += s.kind() == Kind.GET ? 5 + s.job().count() * (s.job().kind() == Job.Kind.MINE && s.job().ore() != Ore.STONE ? 6 : 1) : 1 + s.times() * 0.1;
		return w;
	}

	private boolean cook(Recipes.Recipe r, int n, Set<String> path, boolean gather) {
		boolean mine = path.add(r.result());
		try {
			return cookIt(r, n, path, gather);
		} finally {
			if (mine) path.remove(r.result());
		}
	}

	private boolean cookIt(Recipes.Recipe r, int n, Set<String> path, boolean gather) {
		int times = (n + r.count() - 1) / r.count();
		if (r.smelt()) {
			if (!furnace) {
				furnace = true;
				if (!make("furnace", 1, path, gather)) return false;
			}
			int fuel = (times + 7) / 8;
			if (!make("coal|charcoal", fuel, path, gather)) return false;
		} else if (!r.small() && !table) {
			table = true;
			if (!make("crafting_table", 1, path, gather)) return false;
		}
		for (var e : r.parts().entrySet()) if (!make(e.getKey(), e.getValue() * times, path, gather)) return false;
		steps.add(new Step(r.smelt() ? Kind.SMELT : Kind.CRAFT, null, r, times, r.result()));
		int extra = times * r.count() - n;
		if (extra > 0) have.merge(r.result(), extra, Integer::sum);
		return true;
	}

	/** 이 아이템을 캐서 얻는 작업. 없으면 null */
	static Job job(String id, int n, boolean nether) {
		if (id.endsWith("_log") && !id.startsWith("stripped_")) return new Job(Job.Kind.WOOD, null, n);
		return switch (id) {
			case "sand" -> new Job(Job.Kind.SAND, null, n);
			case "gravel" -> new Job(Job.Kind.GRAVEL, null, n);
			case "dirt" -> new Job(Job.Kind.DIRT, null, n);
			case "sugar_cane", "bamboo" -> new Job(Job.Kind.PLANT, null, n);
			default -> {
				for (Ore o : Ore.values()) if (o.drop.equals(id) && o.nether() == nether) yield new Job(Job.Kind.MINE, o, n);
				yield null;
			}
		};
	}
}
