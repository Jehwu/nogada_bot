package dev.nogadabot;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** 시선. 한 틱에 돌릴 수 있는 각도를 제한해서 마우스로 돌리는 것처럼 움직임 */
final class Look {
	private static final float MAX_TURN = 28;

	private final Bot bot;
	private boolean wanted;
	private float yaw;
	private float pitch;

	Look(Bot bot) {
		this.bot = bot;
	}

	void begin() {
		wanted = false;
	}

	static float yawTo(Vec3 from, Vec3 to) {
		return (float) Math.toDegrees(Math.atan2(-(to.x - from.x), to.z - from.z));
	}

	static float pitchTo(Vec3 from, Vec3 to) {
		double dx = to.x - from.x;
		double dz = to.z - from.z;
		return (float) -Math.toDegrees(Math.atan2(to.y - from.y, Math.sqrt(dx * dx + dz * dz)));
	}

	/** 한 점을 바라봄. 이미 거의 맞췄으면 true */
	boolean at(Vec3 point) {
		LocalPlayer p = bot.player();
		Vec3 eye = p.getEyePosition();
		wanted = true;
		yaw = yawTo(eye, point);
		pitch = pitchTo(eye, point);
		return Math.abs(Mth.wrapDegrees(yaw - p.getYRot())) < 4 && Math.abs(pitch - p.getXRot()) < 4;
	}

	/** 정해진 방향을 바라봄. 이미 거의 맞췄으면 true */
	boolean to(float toYaw, float toPitch) {
		LocalPlayer p = bot.player();
		wanted = true;
		yaw = toYaw;
		pitch = toPitch;
		return Math.abs(Mth.wrapDegrees(yaw - p.getYRot())) < 3 && Math.abs(pitch - p.getXRot()) < 3;
	}

	/** 몸은 그대로 두고 발밑을 봄. 다 숙였으면 true */
	boolean down() {
		LocalPlayer p = bot.player();
		wanted = true;
		yaw = p.getYRot();
		pitch = 90;
		return p.getXRot() > 86;
	}

	/** 걸을 때: 방향만 맞추고 고개는 살짝 아래 */
	float walkTo(double x, double z) {
		LocalPlayer p = bot.player();
		float y = yawTo(p.position(), new Vec3(x, p.getY(), z));
		wanted = true;
		yaw = y;
		pitch = Math.clamp(p.getXRot(), 5, 25);
		return Math.abs(Mth.wrapDegrees(y - p.getYRot()));
	}

	void apply() {
		LocalPlayer p = bot.player();
		float ny = p.getYRot();
		float np = p.getXRot();
		if (wanted) {
			ny += step(Mth.wrapDegrees(yaw - ny));
			np += step(pitch - np);
		}
		np = Math.clamp(np, -90, 90);
		if (Config.enderman && staresAtEnderman(p, ny, np)) {
			// 엔더맨 눈높이에서 벗어나게 고개를 숙임
			np = Math.min(80, Math.max(np + MAX_TURN, 35));
		}
		p.setYRot(ny);
		p.setXRot(np);
	}

	private static float step(float diff) {
		if (Math.abs(diff) < 0.5f) return diff;
		float s = diff * 0.65f;
		if (Math.abs(s) < 1.5f) s = Math.copySign(Math.min(1.5f, Math.abs(diff)), diff);
		return Math.clamp(s, -MAX_TURN, MAX_TURN);
	}

	private boolean staresAtEnderman(LocalPlayer p, float ny, float np) {
		Vec3 view = Vec3.directionFromRotation(np, ny);
		Vec3 eye = p.getEyePosition();
		for (Entity e : bot.level().entitiesForRendering()) {
			if (!BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals("enderman")) continue;
			Vec3 to = e.getEyePosition().subtract(eye);
			double d = to.length();
			if (d > 64 || d < 0.1) continue;
			// 바닐라 판정(0.025)보다 넉넉하게
			if (view.dot(to.normalize()) > 1 - 0.08 / d) return true;
		}
		return false;
	}
}
