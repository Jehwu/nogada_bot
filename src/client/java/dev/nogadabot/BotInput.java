package dev.nogadabot;

import net.minecraft.client.player.ClientInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;

/** 키보드 대신 봇이 누르는 이동 키. 바닐라 KeyboardInput과 같은 계산 */
final class BotInput extends ClientInput {
	boolean forward;
	boolean back;
	boolean left;
	boolean right;
	boolean jump;
	boolean sneak;
	boolean sprint;

	void clear() {
		forward = back = left = right = jump = sneak = sprint = false;
	}

	private static float impulse(boolean a, boolean b) {
		return a == b ? 0 : a ? 1 : -1;
	}

	@Override
	public void tick() {
		keyPresses = new Input(forward, back, left, right, jump, sneak, sprint);
		moveVector = new Vec2(impulse(left, right), impulse(forward, back)).normalized();
	}
}
