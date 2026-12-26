package dev.nogadabot;

import net.minecraft.world.item.ItemStack;

/** 봇이 하는 일 하나 */
public interface Task {
	void tick();

	/** 화면에 뜨는 작업 이름 */
	String title();

	/** 지금 뭐 하는지 */
	String status();

	default int done() {
		return 0;
	}

	/** 0이면 진행도 없음 */
	default int total() {
		return 0;
	}

	default ItemStack icon() {
		return ItemStack.EMPTY;
	}

	/** 생존 행동 때문에 끊겼다가 돌아왔을 때 */
	void resume();

	/** 집으로 가서 끝내기. 굴 안이면 먼저 나옴 */
	void leave(String reason);
}
