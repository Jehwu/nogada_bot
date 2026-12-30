package dev.nogadabot.core;

/** 길찾기가 보는 월드. 블록 한 칸을 비트 값으로 나타냄 */
public interface Grid {
	/** 몸이 지나갈 수 있음 */
	int OPEN = 1;
	/** 위에 설 수 있음 */
	int FLOOR = 2;
	int WATER = 4;
	int LAVA = 8;
	/** 닿으면 아픔 (불, 선인장, 마그마 등) */
	int HURT = 16;
	/** 모래, 자갈처럼 떨어짐 */
	int FALLS = 32;
	/** 캐도 되는 자연 블록 */
	int DIG = 64;
	/** 아직 안 불러온 곳 */
	int UNLOADED = 128;
	/** 손으로 여는 문 */
	int DOOR = 256;
	/** 사람이 지은 것으로 보이는 블록. 바로 옆은 캐지 않음 */
	int BUILT = 512;
	/** 경작지. 뛰거나 떨어지면 망가지므로 평지로만 걸음 */
	int FARM = 1024;
	/** 꽉 찬 한 칸짜리 블록. 그 위에서 뛰면서 블록을 쌓을 수 있음 */
	int FULL = 2048;
	/** 비었거나 풀, 물처럼 그 자리에 바로 블록을 놓을 수 있음 */
	int REPLACE = 4096;
	/** 반블록처럼 낮은 바닥. 여기서 한 칸 위로는 못 뛰어오름 */
	int LOW = 8192;
	/** 우클릭하면 열리거나 바뀌는 블록 */
	int USE = 16384;

	int at(int x, int y, int z);

	default int at(P p) {
		return at(p.x(), p.y(), p.z());
	}

	default boolean open(int x, int y, int z) {
		int f = at(x, y, z);
		return (f & OPEN) != 0 && (f & (LAVA | HURT | UNLOADED)) == 0;
	}

	default boolean liquid(int x, int y, int z) {
		return (at(x, y, z) & (LAVA | WATER)) != 0;
	}

	/** 바닥이 튼튼한지. 모래/자갈은 그 아래까지 막혀 있어야 함 */
	default boolean floor(int x, int y, int z) {
		int f = at(x, y, z);
		if ((f & FLOOR) == 0 || (f & HURT) != 0) return false;
		return (f & FALLS) == 0 || (at(x, y - 1, z) & OPEN) == 0;
	}

	/** (x, y, z)에 발을 두고 서 있을 수 있는지 */
	default boolean stand(int x, int y, int z) {
		if (!open(x, y, z) || !open(x, y + 1, z)) return false;
		return floor(x, y - 1, z) || (at(x, y, z) & WATER) != 0;
	}

	/** 용암이 바로 옆에 있는지 (6방향) */
	default boolean lavaNear(int x, int y, int z) {
		return ((at(x + 1, y, z) | at(x - 1, y, z) | at(x, y + 1, z) | at(x, y - 1, z) | at(x, y, z + 1) | at(x, y, z - 1)) & LAVA) != 0;
	}

	/** 캐도 안전한지: 옆에 용암/물이 없고, 위에서 모래/자갈이 떨어지지 않음 */
	default boolean safeDig(int x, int y, int z) {
		if ((at(x, y, z) & DIG) == 0) return false;
		int around = at(x + 1, y, z) | at(x - 1, y, z) | at(x, y + 1, z) | at(x, y - 1, z) | at(x, y, z + 1) | at(x, y, z - 1);
		if ((around & (LAVA | WATER | UNLOADED | BUILT)) != 0) return false;
		return (at(x, y + 1, z) & FALLS) == 0;
	}

	/** 이미 뚫려 있거나 안전하게 뚫을 수 있는지 */
	default boolean clearable(int x, int y, int z) {
		return open(x, y, z) ? !lavaNear(x, y, z) : safeDig(x, y, z);
	}
}
