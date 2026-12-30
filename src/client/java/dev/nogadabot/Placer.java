package dev.nogadabot;

import java.util.Set;

import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;
import dev.nogadabot.core.Sight;
import dev.nogadabot.mixin.BlockItemInvoker;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** 설계도와 똑같은 모양이 되게 블록 하나를 놓음. 놓기 전에 어떤 모양이 될지 미리 계산해 봄 */
final class Placer {
	enum Result { WORKING, DONE, CANT }

	private record Aim(BlockHitResult hit, float yaw, float pitch) {}

	private static final double[] SPREAD = {0, -0.32, 0.32};
	private static final float[] YAWS = {0, 90, 180, -90, 45, 135, -45, -135, 22.5f, 67.5f, 112.5f, 157.5f, -22.5f, -67.5f, -112.5f, -157.5f};
	private static final Set<String> TOUCHY = Set.of("chest", "barrel", "furnace", "smoker", "hopper", "crafting_table", "trapdoor", "_door", "button", "lever",
			"repeater", "comparator", "daylight_detector", "_bed", "note_block", "dispenser", "dropper", "anvil", "gate", "beacon", "table", "loom",
			"grindstone", "stonecutter", "lectern", "jukebox", "cake", "composter", "cauldron", "flower_pot", "bell", "respawn_anchor", "crafter",
			"redstone_wire", "candle", "sign", "shulker_box", "brewing_stand", "dragon_egg", "shelf", "bookshelf");

	private final Bot bot;
	private P target;
	/** 지금 계산해 보는 칸 */
	private BlockPos trying;
	private Aim aim;
	private Vec3 aimedFrom;
	private int ticks;
	/** 마지막으로 누른 면 (기록용) */
	String last = "";

	Placer(Bot bot) {
		this.bot = bot;
	}

	void reset() {
		target = null;
		aim = null;
	}

	static BlockPos pos(P p) {
		return new BlockPos(p.x(), p.y(), p.z());
	}

	/** 우클릭하면 놓이는 대신 열리거나 바뀌는 블록 */
	static boolean touchy(BlockState s) {
		String n = McGrid.name(s);
		for (String t : TOUCHY) if (n.contains(t)) return true;
		return false;
	}

	/** 지금 선 자리에서 놓을 수 있는지 */
	boolean can(Plan plan, P t, BlockState want, ItemStack stack) {
		return find(plan, t, want, stack) != null;
	}

	/** 매 틱 부름. 손에 stack이 들려 있어야 함 */
	Result tick(Plan plan, P t, BlockState want, ItemStack stack) {
		LocalPlayer p = bot.player();
		if (!t.equals(target)) {
			target = t;
			aim = null;
			ticks = 0;
		}
		if (++ticks > 60) return Result.CANT;
		if (aim == null || aimedFrom.distanceToSqr(p.getEyePosition()) > 0.0025) {
			aim = find(plan, t, want, stack);
			aimedFrom = p.getEyePosition();
			if (aim == null) return Result.CANT;
		}
		boolean sneak = touchy(bot.level().getBlockState(aim.hit.getBlockPos())) && !merges(want, aim.hit);
		if (sneak) {
			bot.input.sneak = true;
			if (!p.isShiftKeyDown()) {
				bot.look.to(aim.yaw, aim.pitch);
				return Result.WORKING;
			}
		}
		if (!bot.look.to(aim.yaw, aim.pitch)) return Result.WORKING;
		if (Plan.fluid(want)) {
			// 양동이는 서버가 시선으로 자리를 정하므로 정말 그 면을 보고 있어야 함
			BlockHitResult h = ray(p.getEyePosition(), p.getEyePosition().add(p.getViewVector(1).scale(bot.hands.reach())));
			if (h.getType() == HitResult.Type.MISS || !h.getBlockPos().equals(aim.hit.getBlockPos()) || h.getDirection() != aim.hit.getDirection()) return Result.WORKING;
			bot.hands.useOnce();
			return Result.DONE;
		}
		trying = pos(t);
		BlockState now = predict(stack, aim.hit);
		if (now == null || !plan.placed(now, want)) {
			aim = null;
			return Result.WORKING;
		}
		BlockPos at = aim.hit.getBlockPos();
		last = p.getEyePosition() + " " + at + " " + aim.hit.getDirection() + " " + aim.hit.getLocation() + " " + stack;
		bot.hands.press(new P(at.getX(), at.getY(), at.getZ()), aim.hit.getLocation(), aim.hit.getDirection());
		return Result.DONE;
	}

	/** 상자 옆에 상자를 놓을 땐 웅크리지 않아야 큰 상자로 붙음 */
	private boolean merges(BlockState want, BlockHitResult hit) {
		return McGrid.name(want).endsWith("chest") && !McGrid.name(bot.level().getBlockState(hit.getBlockPos())).endsWith("chest")
				&& !touchy(bot.level().getBlockState(hit.getBlockPos()));
	}

	private BlockHitResult ray(Vec3 from, Vec3 to) {
		return bot.level().clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, bot.player()));
	}

	private Aim find(Plan plan, P t, BlockState want, ItemStack stack) {
		LocalPlayer p = bot.player();
		Vec3 eye = p.getEyePosition();
		BlockPos at = pos(t);
		trying = at;
		boolean fluid = Plan.fluid(want);
		if (!fluid && !(stack.getItem() instanceof BlockItem)) return null;
		Aim forced = null;
		for (Direction d : Direction.values()) {
			// 옆 블록 쪽 면
			BlockPos n = at.relative(d);
			BlockState s = bot.level().getBlockState(n);
			if (s.isAir() || s.canBeReplaced() || s.getShape(bot.level(), n).isEmpty()) continue;
			if (fluid && (touchy(s) || s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlockContainer)) continue;
			double fx = t.x() + 0.5 + d.getStepX() * 0.5;
			double fy = t.y() + 0.5 + d.getStepY() * 0.5;
			double fz = t.z() + 0.5 + d.getStepZ() * 0.5;
			for (double a : SPREAD) {
				for (double b : SPREAD) {
					Vec3 point = d.getAxis() == Direction.Axis.X ? new Vec3(fx, fy + a, fz + b) : d.getAxis() == Direction.Axis.Y ? new Vec3(fx + a, fy, fz + b) : new Vec3(fx + a, fy + b, fz);
					Vec3 dir = point.subtract(eye);
					double len = dir.length();
					if (len > bot.hands.reach()) continue;
					BlockHitResult h = ray(eye, eye.add(dir.scale((Math.min(len + 0.8, bot.hands.reach())) / len)));
					if (h.getType() == HitResult.Type.MISS) continue;
					boolean itself = h.getBlockPos().equals(at);
					if (itself ? fluid || !bot.level().getBlockState(at).canBeReplaced() : !h.getBlockPos().equals(n) || h.getDirection() != d.getOpposite()) continue;
					float yaw = Look.yawTo(eye, h.getLocation());
					float pitch = Look.pitchTo(eye, h.getLocation());
					if (fluid) return new Aim(h, yaw, pitch);
					if (fits(plan, stack, h, want, yaw, pitch)) return new Aim(h, yaw, pitch);
					if (forced == null) forced = turned(plan, stack, h, want);
				}
			}
		}
		return forced;
	}

	/** 그 면을 누르되 다른 쪽을 봐야 방향이 맞는 블록 */
	private Aim turned(Plan plan, ItemStack stack, BlockHitResult h, BlockState want) {
		for (float pitch : new float[] {15, 80, -80}) {
			for (float yaw : YAWS) if (fits(plan, stack, h, want, yaw, pitch)) return new Aim(h, yaw, pitch);
		}
		return null;
	}

	private boolean fits(Plan plan, ItemStack stack, BlockHitResult h, BlockState want, float yaw, float pitch) {
		LocalPlayer p = bot.player();
		float oldYaw = p.getYRot();
		float oldPitch = p.getXRot();
		// 조준이 조금 어긋나도 결과가 같은 방향만
		for (float off : new float[] {0, 3, -3}) {
			p.setYRot(yaw + off);
			p.setXRot(Math.clamp(pitch + off, -90, 90));
			BlockState s = predict(stack, h);
			p.setYRot(oldYaw);
			p.setXRot(oldPitch);
			if (s == null || !plan.placed(s, want)) return false;
		}
		return true;
	}

	private BlockState predict(ItemStack stack, BlockHitResult h) {
		if (!(stack.getItem() instanceof BlockItem item)) return null;
		BlockPlaceContext c = new BlockPlaceContext(bot.player(), InteractionHand.MAIN_HAND, stack, h);
		if (!c.canPlace()) return null;
		c = item.updatePlacementContext(c);
		if (c == null || !c.getClickedPos().equals(trying)) return null;
		return ((BlockItemInvoker) item).nogadabot$placementState(c);
	}

	// ───────── 어디 서야 하는지 ─────────

	/** 이쪽 옆 블록을 눌러야만 방향이 맞는 블록이면 그쪽. 아무 데나 되면 null */
	private static Direction support(BlockState want) {
		String n = McGrid.name(want);
		boolean behind = n.endsWith("_trapdoor") || n.equals("ladder") || n.endsWith("wall_torch") || n.endsWith("wall_sign");
		if (!behind && !n.equals("hopper")) return null;
		for (var p : want.getProperties()) {
			if (p.getName().equals("facing") && want.getValue(p) instanceof Direction d) return behind ? d.getOpposite() : d;
		}
		return null;
	}

	/** (x, y, z)에 서면 t에 놓을 수 있을 것 같은지. 길찾기에서 많이 불리므로 대충 봄 */
	static boolean reaches(Grid g, int x, int y, int z, P t, BlockState want, double reach) {
		Direction only = support(want);
		if (t.x() == x && t.z() == z && (t.y() == y || t.y() == y + 1)) return false;
		double ex = x + 0.5;
		double ey = y + 1.62;
		double ez = z + 0.5;
		double cx = t.x() + 0.5 - ex;
		double cy = t.y() + 0.5 - ey;
		double cz = t.z() + 0.5 - ez;
		if (cx * cx + cy * cy + cz * cz > reach * reach) return false;
		for (Direction d : Direction.values()) {
			int dx = d.getStepX();
			int dy = d.getStepY();
			int dz = d.getStepZ();
			int f = g.at(t.x() + dx, t.y() + dy, t.z() + dz);
			if ((f & Grid.OPEN) != 0 || only != null && d != only) continue;
			// 그 면이 눈 쪽을 보고 있어야 함
			double px = t.x() + 0.5 + dx * 0.49;
			double py = t.y() + 0.5 + dy * 0.49;
			double pz = t.z() + 0.5 + dz * 0.49;
			if ((px - ex) * dx + (py - ey) * dy + (pz - ez) * dz <= 0.08) continue;
			// 모서리에 걸쳐 겨우 보이는 자리는 실제로는 안 되므로, 면의 여러 점 중 절반 넘게 보여야 함
			int seen = 0;
			for (int i = 0; i < 5; i++) {
				double a = i == 1 ? 0.3 : i == 2 ? -0.3 : 0;
				double b = i == 3 ? 0.3 : i == 4 ? -0.3 : 0;
				if (Sight.clear(g, ex, ey, ez, px + (dx != 0 ? 0 : a), py + (dx != 0 ? a : dz != 0 ? b : 0), pz + (dz != 0 ? 0 : b))) seen++;
			}
			if (seen >= 3) return true;
		}
		return false;
	}
}
