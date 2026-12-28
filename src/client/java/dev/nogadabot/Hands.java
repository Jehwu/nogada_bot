package dev.nogadabot;

import dev.nogadabot.core.P;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** 캐기, 놓기, 때리기, 쓰기. 전부 조준이 맞은 뒤에만 함 */
final class Hands {
	enum Result { WORKING, DONE, FAIL, NO_TOOL }

	private final Bot bot;
	private P target;
	private int ticks;
	private int hidden;
	private int missed;
	private boolean minedThisTick;
	private boolean mining;
	private boolean useWanted;

	Hands(Bot bot) {
		this.bot = bot;
	}

	void begin() {
		minedThisTick = false;
		useWanted = false;
		Hooks.keepMining = false;
		Hooks.keepUsing = false;
	}

	/** 틱 끝: 이번 틱에 안 쓴 동작은 놓음 */
	void end() {
		LocalPlayer p = bot.player();
		if (!minedThisTick && mining) {
			bot.mc.gameMode.stopDestroyBlock();
			mining = false;
			target = null;
		}
		Hooks.keepMining = minedThisTick;
		if (!useWanted && p.isUsingItem()) bot.mc.gameMode.releaseUsingItem(p);
		Hooks.keepUsing = useWanted;
	}

	void release() {
		begin();
		if (bot.mc.gameMode != null && bot.player() != null) end();
		mining = false;
		target = null;
	}

	double reach() {
		return bot.player().blockInteractionRange() - 0.1;
	}

	private BlockHitResult clip(Vec3 from, Vec3 to, ClipContext.Block shape) {
		return bot.level().clip(new ClipContext(from, to, shape, ClipContext.Fluid.NONE, bot.player()));
	}

	/** 눈에서 보이는 블록 표면의 한 점. 풀에도 안 가리는 점을 먼저 찾음. 없으면 null */
	Vec3 visible(P b) {
		Vec3 p = visible(b, ClipContext.Block.OUTLINE);
		return p != null ? p : visible(b, ClipContext.Block.COLLIDER);
	}

	private Vec3 visible(P b, ClipContext.Block see) {
		Vec3 eye = bot.player().getEyePosition();
		BlockPos pos = new BlockPos(b.x(), b.y(), b.z());
		var shape = bot.level().getBlockState(pos).getShape(bot.level(), pos);
		if (shape.isEmpty()) return null;
		AABB box = shape.bounds().move(pos);
		Vec3 c = box.getCenter();
		double hx = (box.maxX - box.minX) / 2;
		double hy = (box.maxY - box.minY) / 2;
		double hz = (box.maxZ - box.minZ) / 2;
		Vec3 best = null;
		double bestD = Double.MAX_VALUE;
		for (Direction d : Direction.values()) {
			double nx = d.getStepX();
			double ny = d.getStepY();
			double nz = d.getStepZ();
			Vec3 face = c.add(nx * hx, ny * hy, nz * hz);
			if ((eye.x - face.x) * nx + (eye.y - face.y) * ny + (eye.z - face.z) * nz <= 0.01) continue;
			for (int i = 0; i < 5; i++) {
				double a = i == 0 ? 0 : (i & 1) == 0 ? 0.3 : -0.3;
				double e = i == 0 ? 0 : i <= 2 ? 0.3 : -0.3;
				Vec3 pt = nx != 0 ? face.add(0, a * 2 * hy, e * 2 * hz) : ny != 0 ? face.add(a * 2 * hx, 0, e * 2 * hz) : face.add(a * 2 * hx, e * 2 * hy, 0);
				double dist = pt.distanceTo(eye);
				if (dist > reach() || dist >= bestD) continue;
				Vec3 beyond = pt.add(pt.subtract(eye).normalize().scale(0.05));
				BlockHitResult h = clip(eye, beyond, see);
				if (h.getType() == HitResult.Type.MISS || h.getBlockPos().equals(pos)) {
					best = pt;
					bestD = dist + (i == 0 ? -0.2 : 0);
				}
			}
		}
		return best;
	}

	/** 눈에서 그 점까지 막힌 게 없는지 */
	boolean clear(Vec3 to) {
		return clip(bot.player().getEyePosition(), to, ClipContext.Block.OUTLINE).getType() == HitResult.Type.MISS;
	}

	/** 눈에서 그 블록 가운데로 볼 때 맨 앞에 걸리는 블록 */
	P inFront(P b) {
		BlockHitResult h = clip(bot.player().getEyePosition(), new Vec3(b.x() + 0.5, b.y() + 0.5, b.z() + 0.5), ClipContext.Block.COLLIDER);
		if (h.getType() == HitResult.Type.MISS) return null;
		return new P(h.getBlockPos().getX(), h.getBlockPos().getY(), h.getBlockPos().getZ());
	}

	/** 부딪히지 않는 작물 하나 캐기. 사라지면 DONE */
	Result harvest(P b) {
		BlockPos pos = new BlockPos(b.x(), b.y(), b.z());
		if (bot.level().getBlockState(pos).isAir()) {
			target = null;
			return Result.DONE;
		}
		if (!b.equals(target)) {
			target = b;
			ticks = 0;
		}
		if (++ticks > 60) return Result.FAIL;
		Vec3 point = visible(b, ClipContext.Block.OUTLINE);
		if (point == null) return ticks > 15 ? Result.FAIL : Result.WORKING;
		if (!bot.look.at(point)) return Result.WORKING;
		Vec3 eye = bot.player().getEyePosition();
		BlockHitResult hit = clip(eye, eye.add(bot.player().getViewVector(1).scale(reach())), ClipContext.Block.OUTLINE);
		if (hit.getType() == HitResult.Type.MISS || !hit.getBlockPos().equals(pos)) return Result.WORKING;
		if (bot.mc.gameMode.continueDestroyBlock(pos, hit.getDirection())) swing(bot.player());
		minedThisTick = true;
		mining = true;
		return Result.WORKING;
	}

	/** 우클릭 한 번 (낚싯대). 누르고 있지 않음 */
	void useOnce() {
		LocalPlayer p = bot.player();
		bot.mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
		p.swing(InteractionHand.MAIN_HAND, p.getMainHandItem().getInteractAnimation(), false);
	}

	/** 블록 하나 캐기. 매 틱 부름 */
	Result dig(P b) {
		LocalPlayer p = bot.player();
		BlockPos pos = new BlockPos(b.x(), b.y(), b.z());
		BlockState s = bot.level().getBlockState(pos);
		if (s.isAir() || s.getCollisionShape(bot.level(), pos).isEmpty()) {
			target = null;
			return Result.DONE;
		}
		if (!b.equals(target)) {
			target = b;
			ticks = hidden = missed = 0;
		}
		if (++ticks > 600 || s.getDestroySpeed(bot.level(), pos) < 0) return Result.FAIL;
		int tool = bot.inv.toolFor(s);
		if (tool < 0) return Result.NO_TOOL;
		if (!bot.inv.hold(tool)) return Result.WORKING;
		Vec3 point = visible(b);
		if (point == null) return ++hidden > 10 ? Result.FAIL : Result.WORKING;
		hidden = 0;
		boolean aimed = bot.look.at(point);
		Vec3 eye = p.getEyePosition();
		BlockHitResult hit = clip(eye, eye.add(p.getViewVector(1).scale(reach())), ClipContext.Block.OUTLINE);
		if (hit.getType() == HitResult.Type.MISS) return ++missed > 60 ? Result.FAIL : Result.WORKING;
		BlockPos at = hit.getBlockPos();
		if (((DigDelay) bot.mc.gameMode).nogadabot$digDelay() > 0) {
			// 바닐라처럼 왼쪽 버튼을 누른 채 시선을 옮기는 동안 대기 시간이 줄어듦
			if (bot.mc.gameMode.continueDestroyBlock(at, hit.getDirection())) swing(p);
			minedThisTick = true;
			mining = true;
			return Result.WORKING;
		}
		if (!at.equals(pos)) {
			// 풀, 꽃, 덩굴이 앞을 가리면 그것부터 치움
			if (!aimed || !plant(at)) return (missed += aimed ? 5 : 1) > 60 ? Result.FAIL : Result.WORKING;
		}
		if (bot.mc.gameMode.continueDestroyBlock(at, hit.getDirection())) swing(p);
		if (at.equals(pos) && bot.level().getBlockState(pos).isAir()) bot.countBroken();
		minedThisTick = true;
		mining = true;
		return Result.WORKING;
	}

	/** 치워도 되는 풀, 꽃, 덩굴인지 (작물과 횃불은 아님) */
	private boolean plant(BlockPos at) {
		BlockState s = bot.level().getBlockState(at);
		return !s.isAir() && s.getCollisionShape(bot.level(), at).isEmpty() && s.getDestroySpeed(bot.level(), at) <= 0.2f && s.getDestroySpeed(bot.level(), at) >= 0
				&& !(s.getBlock() instanceof CropBlock) && !McGrid.name(s).contains("torch")
				&& (bot.grid.at(at.getX(), at.getY(), at.getZ()) & dev.nogadabot.core.Grid.BUILT) == 0;
	}

	private void swing(LocalPlayer p) {
		p.swing(InteractionHand.MAIN_HAND, p.getMainHandItem().getAttackAnimation(), false);
		p.connection.send(ServerboundPunchPacket.INSTANCE);
	}

	/** 블록 면을 우클릭 (상자, 문, 블록 놓기). 눌렀으면 true */
	boolean click(P b, Vec3 point, Direction face) {
		if (!bot.look.at(point)) return false;
		press(b, point, face);
		return true;
	}

	/** 조준을 이미 맞춘 면을 우클릭 */
	void press(P b, Vec3 point, Direction face) {
		LocalPlayer p = bot.player();
		BlockHitResult hit = new BlockHitResult(point, face, new BlockPos(b.x(), b.y(), b.z()), false);
		var result = bot.mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit);
		if (result.consumesAction()) p.swing(InteractionHand.MAIN_HAND, p.getMainHandItem().getInteractAnimation(), false);
	}

	/** 보이는 면을 찾아서 우클릭 */
	boolean clickVisible(P b) {
		Vec3 point = visible(b);
		if (point == null || !bot.look.at(point)) return false;
		Vec3 eye = bot.player().getEyePosition();
		BlockHitResult hit = clip(eye, point.add(point.subtract(eye).normalize().scale(0.1)), ClipContext.Block.OUTLINE);
		if (hit.getType() == HitResult.Type.MISS) return false;
		if (!hit.getBlockPos().equals(new BlockPos(b.x(), b.y(), b.z()))) {
			// 앞을 가리는 풀은 치우고 다음 틱에 다시
			if (plant(hit.getBlockPos()) && bot.mc.gameMode.continueDestroyBlock(hit.getBlockPos(), hit.getDirection())) {
				swing(bot.player());
				minedThisTick = true;
				mining = true;
			}
			return false;
		}
		return click(b, hit.getLocation(), hit.getDirection());
	}

	/** 손에 든 것(또는 왼손 방패)을 계속 쓰기 */
	void use(InteractionHand hand) {
		LocalPlayer p = bot.player();
		useWanted = true;
		if (!p.isUsingItem()) bot.mc.gameMode.useItem(p, hand);
	}

	/** 눈에서 막히지 않고 보이는 몸의 한 점. 틈새로 발만 보이는 경우도 있어서 여러 높이를 봄 */
	Vec3 hittable(Entity e) {
		var box = e.getBoundingBox();
		Vec3 c = box.getCenter();
		for (double k : new double[] {0.5, 0.15, 0.85}) {
			Vec3 at = new Vec3(c.x, box.minY + (box.maxY - box.minY) * k, c.z);
			if (clear(at)) return at;
		}
		return null;
	}

	/** 칼로 휩쓸면 같이 맞을 만한 곳에 몬스터가 아닌 누가 있는지 */
	boolean bystander(Entity target, boolean onlyPlayers) {
		var box = target.getBoundingBox().inflate(1.5, 0.5, 1.5);
		for (Entity o : bot.level().entitiesForRendering()) {
			if (o == target || o == bot.player() || !(o instanceof net.minecraft.world.entity.LivingEntity) || !o.isAlive()) continue;
			if (!o.getBoundingBox().intersects(box)) continue;
			if (o instanceof Player) return true;
			if (onlyPlayers || net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(o.getType()).getPath().equals("armor_stand")) continue;
			if (!(o instanceof net.minecraft.world.entity.monster.Enemy) || Survival.isPeaceful(o)) return true;
		}
		return false;
	}

	/** 조준이 몬스터에 맞고 쿨타임이 찼으면 때림. 플레이어는 절대 안 때림 */
	boolean attack(Entity e) {
		LocalPlayer p = bot.player();
		if (e instanceof Player || !e.isAlive()) return false;
		if (p.getAttackStrengthScale(0.5f) < 0.97f || p.isUsingItem()) return false;
		if (Inv.id(p.getMainHandItem()).endsWith("_sword") && bystander(e, true)) return false;
		Vec3 eye = p.getEyePosition();
		Vec3 end = eye.add(p.getViewVector(1).scale(p.entityInteractionRange()));
		var at = e.getBoundingBox().inflate(e.getPickRadius()).clip(eye, end);
		if (at.isEmpty()) return false;
		double d = at.get().distanceTo(eye);
		BlockHitResult wall = clip(eye, end, ClipContext.Block.OUTLINE);
		if (wall.getType() != HitResult.Type.MISS && wall.getLocation().distanceTo(eye) < d) return false;
		// 사이에 다른 플레이어나 동물이 있으면 안 때림. 몬스터끼리 겹쳐 있으면 맨 앞에 있는 걸 때림
		Entity front = e;
		for (Entity o : bot.level().entitiesForRendering()) {
			if (o == e || o == p || !o.isPickable()) continue;
			var hit = o.getBoundingBox().inflate(o.getPickRadius()).clip(eye, end);
			if (hit.isEmpty()) continue;
			double od = hit.get().distanceTo(eye);
			if (o instanceof net.minecraft.world.entity.monster.Enemy && !Survival.isPeaceful(o)) {
				if (od < d && o.isAlive()) {
					d = od;
					front = o;
				}
			} else if (od < d + 0.3) {
				return false;
			}
		}
		bot.mc.gameMode.attack(p, front);
		swing(p);
		return true;
	}
}
