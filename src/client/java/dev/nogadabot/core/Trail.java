package dev.nogadabot.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 굴 입구부터 지금 위치까지 지나온 길. 왔다 갔다 한 부분은 지워서 항상 한 줄 */
public final class Trail {
	private final List<P> cells = new ArrayList<>();
	private final Map<P, Integer> index = new HashMap<>();

	public void step(P p) {
		Integer i = index.get(p);
		if (i != null) {
			while (cells.size() > i + 1) index.remove(cells.remove(cells.size() - 1));
			return;
		}
		index.put(p, cells.size());
		cells.add(p);
	}

	public List<P> toEntrance() {
		List<P> r = new ArrayList<>(cells);
		Collections.reverse(r);
		return r;
	}

	public List<P> toFace() {
		return new ArrayList<>(cells);
	}

	public P entrance() {
		return cells.isEmpty() ? null : cells.get(0);
	}

	public P last() {
		return cells.isEmpty() ? null : cells.get(cells.size() - 1);
	}

	/** 지나온 길의 바닥 블록인지 */
	public boolean isFloor(P block) {
		return index.containsKey(block.add(0, 1, 0));
	}

	public int size() {
		return cells.size();
	}

	public void clear() {
		cells.clear();
		index.clear();
	}
}
