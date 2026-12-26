package dev.nogadabot.core;

import java.util.function.Predicate;

/** 특정 칸은 못 캐게 막은 월드 (내려온 계단과 지나온 길의 바닥 보호) */
public record Guard(Grid base, Predicate<P> keep) implements Grid {
	@Override
	public int at(int x, int y, int z) {
		int f = base.at(x, y, z);
		return (f & DIG) != 0 && keep.test(new P(x, y, z)) ? f & ~DIG : f;
	}
}
