package dev.nogadabot;

import java.util.function.Supplier;

/** 내장 팜 설계. 앞(z가 작은 쪽)에 상자가 옴 */
enum Plans {
	CANE("사탕수수 팜", "sugar_cane", "자라면 피스톤이 알아서 잘라서 상자로 모아요. 16포기.", () -> pistons("sugar_cane", "사탕수수 팜")),
	BAMBOO("대나무 팜", "bamboo", "자라면 피스톤이 알아서 잘라서 상자로 모아요. 16포기.", () -> pistons("bamboo", "대나무 팜")),
	IRON("철팜", "iron_ingot", "주민 3명이 좀비를 보고 놀라면 철 골렘이 나와서 용암에 녹아요. 침대 3개와 용암 양동이가 있어야 하고, 주민과 좀비는 직접 넣어야 해요.", Plans::iron),
	TOWER("몹타워", "bone", "높은 데서 떨어진 몬스터를 틈으로 한 대만 때리면 돼요. 경험치, 화약, 뼈, 실이 나와요.", Plans::tower);

	private static final String STONE = "cobblestone";
	private static final String SLAB = "cobblestone_slab[type=bottom]";

	final String label;
	final String icon;
	final String help;
	private final Supplier<Plan> make;
	private Plan plan;

	Plans(String label, String icon, String help, Supplier<Plan> make) {
		this.label = label;
		this.icon = icon;
		this.help = help;
		this.make = make;
	}

	Plan plan() {
		if (plan == null) plan = make.get();
		return plan;
	}

	/** 가운데 물길, 양옆에 작물 8포기씩. 관측기 하나가 한 줄을 다 자름 */
	private static Plan pistons(String crop, String name) {
		Plan p = new Plan(name);
		p.air(0, 0, 0, 6, 5, 9);
		p.fill(2, 0, 1, 4, 0, 9, STONE, 0);
		p.set(3, 0, 0, "chest[facing=north]", 1);
		p.set(3, 0, 1, "hopper[facing=north]", 2);
		p.set(3, 1, 0, SLAB, 13);
		p.set(3, 1, 9, STONE, 10);
		p.set(3, 1, 8, "water[level=0]", 900);
		for (int side = 0; side < 2; side++) {
			int crops = side == 0 ? 2 : 4;
			int push = side == 0 ? 1 : 5;
			int wire = side == 0 ? 0 : 6;
			String in = side == 0 ? "east" : "west";
			p.fill(crops, 1, 1, crops, 1, 8, "dirt", 10);
			p.fill(push, 0, 1, push, 2, 8, STONE, 0);
			p.fill(push, 3, 1, push, 3, 8, "piston[facing=" + in + "]", 31);
			p.fill(wire, 3, 1, wire, 3, 8, STONE, 32);
			p.fill(push, 4, 1, push, 4, 8, STONE, 40);
			p.set(push, 4, 4, "observer[facing=" + in + "]", 41);
			p.fill(wire, 4, 1, wire, 4, 8, "redstone_wire", 42);
			p.fill(crops, 2, 1, crops, 2, 8, crop, 950);
		}
		p.mops.add(900);
		p.wet(3, 1, 1, 3, 3, 8);
		p.optional.add(crop);
		return p;
	}

	/** 주민 방 지붕이 골렘이 나오는 물길. 앞으로 떠밀려 떨어지면 용암에 녹고 철은 아래 상자로 */
	private static Plan iron() {
		Plan p = new Plan("철팜");
		p.anyWood = true;
		// 녹이는 통
		p.air(1, 1, 1, 3, 14, 2);
		p.noStand(1, 1, 1, 3, 14, 2);
		p.noStand(1, 7, 4, 3, 9, 9);
		p.fill(1, 0, 1, 3, 0, 2, STONE, 0);
		p.set(1, 0, 1, "hopper[facing=north]", 2);
		p.set(1, 0, 2, "hopper[facing=north]", 3);
		for (int y = 0; y <= 10; y++) {
			for (int x = 0; x <= 4; x++) p.set(x, y, 0, STONE, y * 10);
			for (int z = 1; z <= 2; z++) {
				p.set(0, y, z, STONE, y * 10);
				p.set(4, y, z, STONE, y * 10);
			}
			if (y <= 5) for (int x = 0; x <= 4; x++) p.set(x, y, 3, STONE, y * 10);
		}
		p.set(1, 0, 0, "chest[facing=north]", 1);
		p.set(1, 1, 0, "glass", 11);
		p.set(3, 1, 1, "water[level=0]", 15);
		p.set(3, 1, 2, "water[level=0]", 15);
		for (int x = 1; x <= 3; x++) {
			p.set(x, 2, 1, "ladder[facing=south]", 22);
			p.set(x, 2, 2, "ladder[facing=north]", 22);
		}
		// 주민 방
		p.fill(0, 6, 3, 4, 6, 10, STONE, 60);
		for (int y = 7; y <= 9; y++) p.fill(0, y, 3, 4, y, 10, STONE, y * 10);
		p.air(2, 7, 4, 2, 8, 4);
		p.air(2, 8, 5, 2, 8, 5);
		p.air(1, 8, 6, 3, 8, 6);
		p.air(1, 7, 7, 3, 9, 9);
		for (int x = 1; x <= 3; x++) {
			p.set(x, 7, 8, "red_bed[part=foot,facing=south]", 75);
			p.set(x, 7, 9, "red_bed[part=head,facing=south]", 75);
		}
		// 주민과 좀비를 넣을 구멍
		p.air(4, 7, 7, 4, 8, 7);
		p.air(3, 7, 4, 4, 8, 4);
		// 지붕 물길과 유리 턱 (유리 위에는 골렘이 안 나옴)
		p.fill(0, 10, 3, 4, 10, 11, STONE, 100);
		p.air(1, 11, 3, 3, 14, 10);
		// 골렘은 물에서 떠올라 한 칸을 더 딛고 두 칸 턱도 넘으므로 세 칸
		for (int y = 11; y <= 13; y++) {
			String rim = y <= 12 ? STONE : "glass";
			// 맨 위 턱까지 쌓으면 물 부을 자리에 손이 안 닿음
			int order = y == 13 ? 890 : y * 10;
			for (int z = 0; z <= 11; z++) {
				p.set(0, y, z, rim, order);
				p.set(4, y, z, rim, order);
			}
			for (int x = 1; x <= 3; x++) {
				p.set(x, y, 0, rim, order);
				p.set(x, y, 11, rim, order);
			}
		}
		for (int x = 1; x <= 3; x++) p.set(x, 11, 10, "water[level=0]", 880);
		// 지붕에 물을 부은 뒤에는 거기 서 있으면 떠밀려 떨어짐
		for (int x = 1; x <= 3; x++) for (int z = 1; z <= 10; z++) for (int y = 11; y <= 14; y++) p.inside.add(new dev.nogadabot.core.P(x, y, z));
		p.sealFrom = 880;
		p.set(2, 3, 2, "lava[level=0]", 900);
		p.set(2, 4, 0, STONE, 905);
		p.mops.add(880);
		p.wet(1, 1, 1, 3, 14, 2);
		p.wet(1, 11, 3, 3, 14, 10);
		p.note = "옆에 뚫린 구멍 두 개로 뒤쪽엔 주민 3명, 앞쪽엔 좀비 1마리를 넣고 막아 주세요. 좀비는 이름표를 붙여야 안 사라져요.";
		return p;
	}

	/** 22칸 떨어지는 어두운 방. 계단으로 올라가고, 다 지으면 구멍을 막음 */
	private static Plan tower() {
		Plan p = new Plan("몹타워");
		p.anyWood = true;
		// 받는 곳
		p.fill(8, 0, 5, 11, 0, 11, STONE, 0);
		p.set(9, 1, 8, "chest[facing=north]", 10);
		p.set(10, 1, 8, "chest[facing=north]", 10);
		for (int x = 9; x <= 10; x++) {
			p.set(x, 1, 9, "hopper[facing=north]", 11);
			p.set(x, 1, 10, "hopper[facing=north]", 12);
			p.set(x, 2, 8, SLAB, 21);
			p.set(x, 2, 9, SLAB, 21);
			p.set(x, 2, 10, SLAB, 21);
		}
		// 떨어지는 통로 벽
		for (int y = 1; y <= 23; y++) {
			for (int x = 8; x <= 11; x++) {
				for (int z = 8; z <= 11; z++) {
					boolean edge = x == 8 || x == 11 || z == 8 || z == 11;
					if (edge && !(z == 8 && x >= 9 && x <= 10 && y <= 2)) p.set(x, y, z, STONE, y * 10);
				}
			}
		}
		p.air(9, 3, 9, 10, 25, 10);
		p.noStand(9, 1, 9, 10, 25, 10);
		p.air(8, 1, 5, 11, 3, 7);
		// 통로를 감아 올라가는 계단
		int[][] steps = {{12, 0, 8}, {12, 1, 9}, {12, 2, 10}, {12, 3, 11}, {12, 3, 12}, {11, 4, 12}, {10, 5, 12}, {9, 6, 12}, {8, 7, 12}, {7, 7, 12},
				{7, 8, 11}, {7, 9, 10}, {7, 10, 9}, {7, 11, 8}, {7, 11, 7}, {8, 12, 7}, {9, 13, 7}, {10, 14, 7}, {11, 15, 7}, {12, 15, 7},
				{12, 16, 8}, {12, 17, 9}, {12, 18, 10}, {12, 19, 11}, {12, 19, 12}, {12, 20, 13}, {12, 21, 14}, {12, 22, 15}, {12, 23, 16}, {12, 24, 17}};
		for (int[] s : steps) {
			if (s[2] >= 13) p.set(s[0], s[1] - 1, s[2], STONE, (s[1] - 1) * 10 + 1);
			p.set(s[0], s[1], s[2], STONE, s[1] * 10 + 2);
			p.air(s[0], s[1] + 1, s[2], s[0], Math.min(24, s[1] + 3), s[2]);
		}
		// 십자 물길
		for (int i = 0; i <= 19; i++) {
			for (int j = 9; j <= 10; j++) {
				if (i == 9 || i == 10) continue;
				p.set(j, 23, i, STONE, 230);
				p.set(i, 23, j, STONE, 230);
				if (i == 0 || i == 19) {
					p.fill(j, 24, i, j, 25, i, STONE, 240);
					p.fill(i, 24, j, i, 25, j, STONE, 240);
				} else {
					p.air(j, 24, i, j, 24, i);
					p.air(i, 24, j, i, 24, j);
				}
			}
			if (i >= 1 && i <= 18 && i != 9 && i != 10) {
				for (int j : new int[] {8, 11}) {
					p.set(j, 24, i, STONE, 240);
					p.set(i, 24, j, STONE, 240);
				}
			}
		}
		// 떨어지면 크게 다치는 구멍은 다락문을 열기 전까지 막아 둠
		for (int x = 9; x <= 10; x++) for (int z = 9; z <= 10; z++) p.plugs.add(new dev.nogadabot.core.P(x, 23, z));
		p.unplugAt = 880;
		// 바닥 네 조각
		for (int x = 1; x <= 18; x++) {
			for (int z = 1; z <= 18; z++) {
				if (x != 9 && x != 10 && z != 9 && z != 10) p.set(x, 25, z, STONE, 250);
			}
		}
		for (int j = 9; j <= 10; j++) {
			p.set(j, 24, 1, "water[level=0]", 252);
			p.set(j, 24, 18, "water[level=0]", 252);
			p.set(1, 24, j, "water[level=0]", 252);
			p.set(18, 24, j, "water[level=0]", 252);
			for (int i = 1; i <= 18; i++) {
				if (i == 9 || i == 10) continue;
				p.set(j, 25, i, "oak_trapdoor[facing=" + (j == 9 ? "east" : "west") + ",half=top,open=true]", 254);
				p.set(i, 25, j, "oak_trapdoor[facing=" + (j == 9 ? "south" : "north") + ",half=top,open=true]", 254);
			}
		}
		// 벽과 지붕
		p.air(1, 26, 1, 18, 27, 18);
		for (int i = 0; i <= 19; i++) {
			for (int y = 26; y <= 27; y++) {
				p.set(i, y, 0, STONE, y * 10);
				p.set(i, y, 19, STONE, y * 10);
				p.set(0, y, i, STONE, y * 10);
				p.set(19, y, i, STONE, y * 10);
			}
		}
		p.fill(0, 28, 0, 19, 28, 19, SLAB, 270 + 5);
		p.fill(1, 28, 1, 18, 28, 18, SLAB, 280);
		p.roofFrom = 280;
		p.roofY = 28;
		// 올라온 구멍은 마지막에 밑에서 막음
		for (int z = 15; z <= 17; z++) p.set(12, 25, z, STONE, 900 + 10 * (17 - z));
		p.sealFrom = 900;
		p.exit = new dev.nogadabot.core.P(12, 25, 16);
		for (int x = 1; x <= 18; x++) for (int z = 1; z <= 18; z++) for (int y = 25; y <= 27; y++) p.inside.add(new dev.nogadabot.core.P(x, y, z));
		p.mops.add(252);
		p.wet(9, 24, 1, 10, 24, 18);
		p.wet(1, 24, 9, 18, 24, 10);
		p.mops.add(280);
		p.mops.add(900);
		return p;
	}
}
